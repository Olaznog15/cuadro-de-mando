package cuadro.web;

import cuadro.calculo.Frecuencia;
import cuadro.cuadromando.CuadroMando;
import cuadro.cuadromando.CuadroMando.Opcion;
import cuadro.cuadromando.Filtro;
import cuadro.cuadromando.Informe.Nodo;
import cuadro.datos.Base;
import cuadro.datos.Registro;
import cuadro.mejora.Evaluaciones;
import cuadro.mejora.Evaluaciones.Evaluacion;
import cuadro.mejora.Evaluaciones.Nivel;
import cuadro.mejora.Evaluaciones.Pregunta;
import cuadro.mejora.Evaluaciones.Respuesta;
import cuadro.mejora.Proyectos;
import cuadro.mejora.Proyectos.Fase;
import cuadro.mejora.Proyectos.Proyecto;
import cuadro.mejora.Proyectos.Tarea;
import cuadro.procesos.Aprobaciones;
import cuadro.procesos.Aprobaciones.Decision;
import cuadro.procesos.Aprobaciones.Pendiente;
import cuadro.procesos.Motor;
import cuadro.procesos.Tramite;
import cuadro.seguridad.Permiso;
import cuadro.seguridad.Usuarios;
import cuadro.seguridad.Vista;
import cuadro.util.ErrorUso;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Parte de la API de los proyectos PDCA, las evaluaciones de 360 grados y sus aprobaciones. */
final class ApiMejora {
    private static final int NOMBRE_MAXIMO = 100;
    private static final int DESCRIPCION_MAXIMA = 2_000;
    private static final int ARCHIVO_MAXIMO = 200;

    private final Base base;
    private final Aprobaciones aprobaciones;
    private final Motor motor;
    private final Usuarios usuarios;
    private final CuadroMando cuadro;
    private final Registro registro;
    private final Proyectos proyectos;
    private final Evaluaciones evaluaciones;

    ApiMejora(Base base, Aprobaciones aprobaciones, Motor motor, Usuarios usuarios, CuadroMando cuadro, Registro registro) {
        this.base = base;
        this.aprobaciones = aprobaciones;
        this.motor = motor;
        this.usuarios = usuarios;
        this.cuadro = cuadro;
        this.registro = registro;
        this.proyectos = new Proyectos(base, aprobaciones);
        this.evaluaciones = new Evaluaciones(base, aprobaciones);
    }

    Map<String, Ruta> rutas() {
        return Map.ofEntries(
                Map.entry("GET /pdca", new Ruta(Permiso.VER, this::listarProyectos)),
                Map.entry("GET /pdca/uno", new Ruta(Permiso.VER, this::leerProyecto)),
                Map.entry("POST /pdca", new Ruta(Permiso.EDITAR, this::guardarProyecto)),
                Map.entry("POST /pdca/borrar", new Ruta(Permiso.EDITAR, p -> cambiarProyecto(p, "ELIMINAR_PDCA", proyectos::borrar))),
                Map.entry("GET /pdca/adjunto", new Ruta(Permiso.VER, this::leerAdjunto)),
                Map.entry("POST /pdca/adjuntos", new Ruta(Permiso.EDITAR, this::guardarAdjunto)),
                Map.entry("POST /pdca/adjuntos/borrar", new Ruta(Permiso.EDITAR, p -> cambiarProyecto(p, "ELIMINAR_ADJUNTO_PDCA",
                        id -> proyectos.borrarAdjunto(id, p.datos().id("adjunto"))))),
                Map.entry("GET /evaluaciones", new Ruta(Permiso.VER, this::listarEvaluaciones)),
                Map.entry("GET /evaluaciones/una", new Ruta(Permiso.VER, this::leerEvaluacion)),
                Map.entry("POST /evaluaciones", new Ruta(Permiso.EDITAR, this::guardarEvaluacion)),
                Map.entry("POST /evaluaciones/borrar", new Ruta(Permiso.EDITAR, p -> cambiar(p, "ELIMINAR_EVALUACION", p.datos().id("id"), () -> evaluaciones.borrar(p.datos().id("id"))))),
                Map.entry("GET /evaluaciones/preguntas", new Ruta(Permiso.VER, this::preguntas)),
                Map.entry("POST /evaluaciones/responder", new Ruta(Permiso.VER, this::evaluar)),
                Map.entry("GET /evaluaciones/informe", new Ruta(Permiso.VER, this::informeEvaluacion)),
                Map.entry("GET /aprobaciones", new Ruta(Permiso.VER, this::listarAprobaciones)),
                Map.entry("POST /aprobaciones", new Ruta(Permiso.VER, this::responder)),
                Map.entry("POST /aprobaciones/solicitar", new Ruta(Permiso.EDITAR, this::solicitar)),
                Map.entry("POST /aprobaciones/anular", new Ruta(Permiso.EDITAR, this::anular)),
                Map.entry("GET /aprobaciones/dibujo", new Ruta(Permiso.VER, this::dibujoTramite)),
                Map.entry("GET /procesos", new Ruta(Permiso.ADMINISTRAR, this::listarProcesos)),
                Map.entry("POST /procesos", new Ruta(Permiso.ADMINISTRAR, this::instalar)),
                Map.entry("POST /procesos/roles", new Ruta(Permiso.ADMINISTRAR, this::ponerRoles)),
                Map.entry("GET /procesos/dibujo", new Ruta(Permiso.ADMINISTRAR, p -> new Archivo("proceso.png", motor.diagrama(p.datos().texto("proceso"), null)))),
                Map.entry("GET /procesos/archivo", new Ruta(Permiso.ADMINISTRAR,
                        p -> new Archivo(p.datos().texto("proceso") + ".bpmn", motor.archivo(p.datos().texto("proceso"))))));
    }

    private Object listarProyectos(Peticion p) {
        Vista vista = usuarios.vista(p.usuario());
        List<Pendiente> pendientes = aprobaciones.pendientes(p.usuario());
        return Map.of("proyectos", proyectos.listar().stream().filter(x -> visible(vista, x.departamentos(), x.empleados()) || espera(pendientes, Tramite.PDCA, x.id()))
                .map(x -> Map.of("id", x.id(), "nombre", x.nombre(), "inicio", x.inicio(), "fin", x.fin(),
                        "situacion", situacion(x.aprobado(), pendientes, Tramite.PDCA, x.id()))).toList());
    }

    private Object leerProyecto(Peticion p) {
        Proyecto x = proyecto(p);
        Filtro m = x.datos().mediciones();
        Map<String, Object> json = new LinkedHashMap<>(Map.of("proyecto", x, "adjuntos", proyectos.adjuntos(x.id())));
        ponerTramite(json, p, Tramite.PDCA, x.id());
        // Los nombres van aparte porque quien consulta puede no ver a todos en las listas.
        json.put("departamentos", nombres(cuadro.departamentos(), x.datos().departamentos()));
        json.put("empleados", nombres(cuadro.empleados(), Stream.concat(x.datos().empleados().stream(), x.datos().tareas().stream().flatMap(t -> t.empleados().stream())).toList()));
        json.put("kpis", !usuarios.vista(p.usuario()).permite(m.departamento(), m.empleado()) ? List.of()
                : cuadro.visiones().stream().map(v -> cuadro.informe(v.id(), m).vision()).flatMap(ApiMejora::kpis)
                        .filter(k -> x.datos().kpis().contains(k.id())).map(ApiInformes::nodo).toList());
        return json;
    }

    private Object guardarProyecto(Peticion p) {
        Datos d = p.datos();
        Datos m = d.dentro("mediciones");
        Filtro mediciones = new Filtro(m.opcion("frecuencia", Frecuencia.class), m.fecha("desde"), m.fecha("hasta"), m.idOpcional("departamento"), m.idOpcional("empleado"));
        List<Tarea> tareas = d.grupos("tareas").stream().map(t -> new Tarea(t.idOpcional("id"), t.opcion("fase", Fase.class), t.textoLibre("nombre", NOMBRE_MAXIMO),
                t.textoLibre("descripcion", DESCRIPCION_MAXIMA), t.fecha("inicio"), t.fecha("fin"), t.ids("empleados"))).toList();
        if (d.idOpcional("id") != null) proyecto(p);
        return base.transaccion(() -> {
            long id = proyectos.guardar(d.idOpcional("id"), new Proyectos.Datos(d.textoLibre("nombre", NOMBRE_MAXIMO), d.textoLibre("descripcion", DESCRIPCION_MAXIMA),
                    d.fecha("inicio"), d.fecha("fin"), mediciones, d.ids("departamentos"), d.ids("empleados"), d.ids("kpis"), tareas));
            registro.anotar(p.usuario().cuenta(), "GUARDAR_PDCA", String.valueOf(id));
            return Map.of("id", id);
        });
    }

    private Object leerAdjunto(Peticion p) {
        var a = proyectos.leerAdjunto(proyecto(p).id(), p.datos().id("adjunto"));
        return new Archivo(a.nombre(), a.bytes());
    }

    private Object guardarAdjunto(Peticion p) {
        Datos d = p.datos();
        d.texto("nombre");
        byte[] contenido = p.archivo();
        return cambiarProyecto(p, "ADJUNTAR_PDCA", id -> proyectos.guardarAdjunto(id, d.idOpcional("tarea"), d.textoLibre("nombre", ARCHIVO_MAXIMO), contenido));
    }

    /** Quien edita ve todas; los demás, las publicadas en las que se les evalúa. */
    private Object listarEvaluaciones(Peticion p) {
        List<Pendiente> pendientes = aprobaciones.pendientes(p.usuario());
        Long yo = p.usuario().empleado();
        boolean edita = p.usuario().permisos().contains(Permiso.EDITAR);
        return Map.of("evaluaciones", evaluaciones.listar().stream().filter(e -> edita || e.publicada() && e.datos().evaluados().contains(yo))
                .map(e -> Map.of("id", e.id(), "nombre", e.datos().nombre(), "anio", e.datos().anio(),
                        "situacion", situacion(e.publicada(), pendientes, Tramite.EVALUACION, e.id()),
                        "evaluados", nombres(cuadro.empleados(), edita ? e.datos().evaluados() : List.of(yo)))).toList(),
                "encargos", yo == null ? List.of() : evaluaciones.encargos(yo));
    }

    private Object leerEvaluacion(Peticion p) {
        Evaluacion e = evaluaciones.leer(p.datos().id("id"));
        Map<String, Object> json = new LinkedHashMap<>(Map.of("evaluacion", e));
        ponerTramite(json, p, Tramite.EVALUACION, e.id());
        if (!p.usuario().permisos().contains(Permiso.EDITAR) && !espera(aprobaciones.pendientes(p.usuario()), Tramite.EVALUACION, e.id())) throw sinPermiso();
        json.put("empleados", nombres(cuadro.empleados(), Stream.concat(e.datos().evaluados().stream(), e.datos().evaluadores().stream()).toList()));
        return json;
    }

    private Object guardarEvaluacion(Peticion p) {
        Datos d = p.datos();
        List<Pregunta> preguntas = d.grupos("preguntas").stream()
                .map(x -> new Pregunta(null, x.textoLibre("nombre", NOMBRE_MAXIMO), x.textoLibre("descripcion", DESCRIPCION_MAXIMA))).toList();
        List<Nivel> niveles = d.grupos("niveles").stream().map(x -> new Nivel(x.entero("valor"), x.textoLibre("nombre", NOMBRE_MAXIMO))).toList();
        return base.transaccion(() -> {
            long id = evaluaciones.guardar(d.idOpcional("id"), new Evaluaciones.Datos(d.textoLibre("nombre", NOMBRE_MAXIMO), d.entero("anio"),
                    d.textoLibre("descripcion", DESCRIPCION_MAXIMA), preguntas, niveles, d.ids("evaluados"), d.ids("evaluadores")));
            registro.anotar(p.usuario().cuenta(), "GUARDAR_EVALUACION", String.valueOf(id));
            return Map.of("id", id);
        });
    }

    private Object preguntas(Peticion p) {
        Datos d = p.datos();
        List<Respuesta> respuestas = evaluaciones.respuestas(d.id("id"), d.id("evaluado"), empleado(p));
        var e = evaluaciones.leer(d.id("id")).datos();
        return Map.of("nombre", e.nombre(), "descripcion", e.descripcion(), "preguntas", e.preguntas(), "niveles", e.niveles(), "respuestas", respuestas);
    }

    private Object evaluar(Peticion p) {
        Datos d = p.datos();
        List<Respuesta> respuestas = d.grupos("respuestas").stream().map(r -> new Respuesta(r.id("pregunta"), r.entero("valor"), r.textoLibre("comentario", DESCRIPCION_MAXIMA))).toList();
        return cambiar(p, "RESPONDER_EVALUACION", d.id("id"), () -> evaluaciones.evaluar(d.id("id"), d.id("evaluado"), empleado(p), respuestas));
    }

    private Object informeEvaluacion(Peticion p) {
        Datos d = p.datos();
        if (!p.usuario().permisos().contains(Permiso.EDITAR) && !Long.valueOf(d.id("evaluado")).equals(p.usuario().empleado())) throw sinPermiso();
        return Map.of("informe", evaluaciones.informe(d.id("id"), d.id("evaluado")), "niveles", evaluaciones.leer(d.id("id")).datos().niveles());
    }

    /** Solo lo que esta cuenta puede responder. */
    private Object listarAprobaciones(Peticion p) {
        Map<Long, String> pdca = new LinkedHashMap<>();
        proyectos.listar().forEach(x -> pdca.put(x.id(), x.nombre()));
        Map<Long, String> evaluacion = new LinkedHashMap<>();
        evaluaciones.listar().forEach(e -> evaluacion.put(e.id(), e.datos().nombre()));
        return Map.of("aprobaciones", aprobaciones.pendientes(p.usuario()).stream().filter(Pendiente::puede)
                .map(x -> Map.of("tramite", x.tramite(), "elemento", x.elemento(), "paso", x.nombre(),
                        "nombre", (x.tramite() == Tramite.PDCA ? pdca : evaluacion).getOrDefault(x.elemento(), "–"))).toList());
    }

    private Object responder(Peticion p) {
        Datos d = p.datos();
        long id = d.id("elemento");
        Decision decision = new Decision(d.si("aprobado"), d.textoLibre("motivo", DESCRIPCION_MAXIMA), d.si("seguir"));
        Tramite tramite = d.opcion("tramite", Tramite.class);
        return cambiar(p, decision.aprobado() ? "APROBAR" : "RECHAZAR", tramite + " " + id, () -> {
            if (tramite == Tramite.PDCA) proyectos.responder(id, d.texto("paso"), decision, p.usuario());
            else evaluaciones.responder(id, d.texto("paso"), decision, p.usuario());
        });
    }

    private Object solicitar(Peticion p) {
        long id = p.datos().id("elemento");
        Tramite tramite = p.datos().opcion("tramite", Tramite.class);
        motor.procesos(); // arranca el motor antes de ocupar la base de datos
        return cambiar(p, "SOLICITAR_APROBACION", tramite + " " + id, () -> {
            if (tramite == Tramite.PDCA) proyectos.solicitar(id, p.usuario());
            else evaluaciones.solicitar(id, p.usuario());
        });
    }

    private Object anular(Peticion p) {
        long id = p.datos().id("elemento");
        Tramite tramite = p.datos().opcion("tramite", Tramite.class);
        return cambiar(p, "ANULAR_APROBACION", tramite + " " + id, () -> aprobaciones.anular(tramite, id));
    }

    private Object dibujoTramite(Peticion p) {
        return new Archivo("proceso.png", aprobaciones.dibujo(p.datos().opcion("tramite", Tramite.class), p.datos().id("elemento")));
    }

    private Object listarProcesos(Peticion p) {
        return Map.of("procesos", motor.procesos().stream().map(x -> Map.of("clave", x.clave(), "nombre", x.nombre() == null ? x.clave() : x.nombre(), "version", x.version(),
                "pasos", x.pasos().stream().map(paso -> Map.of("nombre", paso, "roles", aprobaciones.roles(x.clave(), paso))).toList())).toList(),
                "roles", usuarios.roles().stream().filter(r -> !r.permisos().contains(Permiso.ADMINISTRAR)).map(r -> Map.of("id", r.id(), "nombre", r.nombre())).toList());
    }

    private Object instalar(Peticion p) {
        byte[] bpmn = p.archivo();
        motor.instalar(bpmn);
        registro.anotar(p.usuario().cuenta(), "INSTALAR_PROCESO", p.datos().textoLibre("nombre", ARCHIVO_MAXIMO));
        return Map.of();
    }

    private Object ponerRoles(Peticion p) {
        Datos d = p.datos();
        return cambiar(p, "ROLES_PROCESO", d.texto("proceso") + " " + d.texto("paso") + " " + d.ids("roles"),
                () -> aprobaciones.ponerRoles(d.texto("proceso"), d.texto("paso"), d.ids("roles")));
    }

    private interface Cambio {
        void hacer(long id);
    }

    private Object cambiarProyecto(Peticion p, String accion, Cambio cambio) {
        long id = proyecto(p).id();
        return cambiar(p, accion, id, () -> cambio.hacer(id));
    }

    private Object cambiar(Peticion p, String accion, Object detalle, Runnable cambio) {
        registro.cambiar(p.usuario().cuenta(), accion, detalle, cambio);
        return Map.of();
    }

    /** El proyecto pedido, si la cuenta puede verlo. */
    private Proyecto proyecto(Peticion p) {
        Proyecto x = proyectos.leer(p.datos().id("id"));
        if (!visible(usuarios.vista(p.usuario()), x.datos().departamentos(), x.datos().empleados())
                && !espera(aprobaciones.pendientes(p.usuario()), Tramite.PDCA, x.id())) throw sinPermiso();
        return x;
    }

    private void ponerTramite(Map<String, Object> json, Peticion p, Tramite tramite, long id) {
        json.put("pendientes", aprobaciones.pendientes(tramite, id, p.usuario()));
        json.put("respuestas", aprobaciones.respuestas(tramite, id));
    }

    private static long empleado(Peticion p) {
        if (p.usuario().empleado() == null) throw new ErrorUso("Tu cuenta no está unida a ninguna ficha de empleado");
        return p.usuario().empleado();
    }

    private static boolean visible(Vista vista, List<Long> departamentos, List<Long> empleados) {
        return vista.todo() || departamentos.stream().anyMatch(d -> vista.permite(d, null)) || empleados.stream().anyMatch(e -> vista.permite(null, e));
    }

    private static boolean espera(List<Pendiente> pendientes, Tramite tramite, long id) {
        return pendientes.stream().anyMatch(x -> x.puede() && x.tramite() == tramite && x.elemento() == id);
    }

    private static String situacion(boolean aprobado, List<Pendiente> pendientes, Tramite tramite, long id) {
        if (aprobado) return tramite == Tramite.PDCA ? "APROBADO" : "PUBLICADA";
        return pendientes.stream().anyMatch(x -> x.tramite() == tramite && x.elemento() == id) ? "EN_APROBACION" : "BORRADOR";
    }

    private static List<Opcion> nombres(List<Opcion> todos, List<Long> ids) {
        return todos.stream().filter(o -> ids.contains(o.id())).toList();
    }

    private static Stream<Nodo> kpis(Nodo vision) {
        return vision.hijos().stream().flatMap(p -> p.hijos().stream()).flatMap(o -> o.hijos().stream());
    }

    private static ErrorUso sinPermiso() {
        return new ErrorUso("Tu cuenta no puede consultar esos datos");
    }
}
