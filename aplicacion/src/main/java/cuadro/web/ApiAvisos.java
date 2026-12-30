package cuadro.web;

import cuadro.avisos.Agenda;
import cuadro.avisos.Agenda.Anuncio;
import cuadro.avisos.Agenda.Nota;
import cuadro.avisos.Cartero.Seguridad;
import cuadro.avisos.Cartero.Servidor;
import cuadro.avisos.Correo;
import cuadro.avisos.Tareas;
import cuadro.avisos.Tareas.Avisar;
import cuadro.avisos.Tareas.Aviso;
import cuadro.avisos.Tareas.Cuando;
import cuadro.avisos.Tareas.Tarea;
import cuadro.avisos.Tareas.Tipo;
import cuadro.calculo.Frecuencia;
import cuadro.cuadromando.Ajustes;
import cuadro.cuadromando.Historico.Nivel;
import cuadro.datos.Registro;
import cuadro.seguridad.Permiso;
import cuadro.seguridad.Usuarios;
import cuadro.util.ErrorUso;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Parte de la API de la agenda, los anuncios, las tareas programadas y el correo. */
final class ApiAvisos {
    private static final int NOMBRE_MAXIMO = 100;
    private static final int TEXTO_MAXIMO = 2_000;
    private static final int DIRECCIONES_MAXIMO = 500;

    private final Agenda agenda;
    private final Tareas tareas;
    private final Correo correo;
    private final Ajustes ajustes;
    private final Usuarios usuarios;
    private final Registro registro;
    private final Clock reloj;

    ApiAvisos(Agenda agenda, Tareas tareas, Correo correo, Ajustes ajustes, Usuarios usuarios, Registro registro, Clock reloj) {
        this.agenda = agenda;
        this.tareas = tareas;
        this.correo = correo;
        this.ajustes = ajustes;
        this.usuarios = usuarios;
        this.registro = registro;
        this.reloj = reloj;
    }

    Map<String, Ruta> rutas() {
        return Map.ofEntries(
                Map.entry("GET /notas", new Ruta(Permiso.VER, p -> Map.of("notas", agenda.notas(p.usuario().id(), p.datos().fecha("mes")), "correo", correo.activo()))),
                Map.entry("POST /notas", new Ruta(Permiso.VER, this::guardarNota)),
                Map.entry("POST /notas/borrar", new Ruta(Permiso.VER, p -> hecho(() -> agenda.borrarNota(p.usuario().id(), p.datos().id("id"))))),
                Map.entry("GET /anuncios", new Ruta(Permiso.VER, p -> Map.of("anuncios", agenda.vigentes(p.usuario().id(), LocalDateTime.now(reloj))))),
                Map.entry("GET /anuncios/todos", new Ruta(Permiso.ADMINISTRAR, _ -> Map.of("anuncios", agenda.anuncios(),
                        "usuarios", usuarios.listar().stream().map(u -> Map.of("id", u.id(), "nombre", u.nombre())).toList()))),
                Map.entry("POST /anuncios", new Ruta(Permiso.ADMINISTRAR, this::guardarAnuncio)),
                Map.entry("POST /anuncios/borrar", new Ruta(Permiso.ADMINISTRAR, p -> cambiar(p, "ELIMINAR_ANUNCIO", p.datos().id("id"), () -> agenda.borrarAnuncio(p.datos().id("id"))))),
                Map.entry("GET /tareas", new Ruta(Permiso.ADMINISTRAR, _ -> Map.of("tareas", tareas.listar(), "tipos", List.of(Tipo.values()), "avisar", List.of(Avisar.values())))),
                Map.entry("GET /tareas/ejecuciones", new Ruta(Permiso.ADMINISTRAR, p -> Map.of("ejecuciones", tareas.ejecuciones(p.datos().id("id"))))),
                Map.entry("POST /tareas", new Ruta(Permiso.ADMINISTRAR, this::guardarTarea)),
                Map.entry("POST /tareas/borrar", new Ruta(Permiso.ADMINISTRAR, p -> cambiar(p, "ELIMINAR_TAREA", p.datos().id("id"), () -> tareas.borrar(p.datos().id("id"))))),
                Map.entry("POST /tareas/hacer", new Ruta(Permiso.ADMINISTRAR, this::hacerTarea)),
                Map.entry("GET /correo", new Ruta(Permiso.ADMINISTRAR, this::leerCorreo)),
                Map.entry("POST /correo", new Ruta(Permiso.ADMINISTRAR, this::guardarCorreo)),
                Map.entry("POST /correo/probar", new Ruta(Permiso.ADMINISTRAR, p -> hecho(() -> correo.probar(p.datos().texto("para"), ajustes.textos())))),
                Map.entry("POST /correo/enviar", new Ruta(Permiso.ADMINISTRAR, this::enviar)),
                Map.entry("POST /correo/reintentar", new Ruta(Permiso.ADMINISTRAR, p -> hecho(() -> correo.reintentar(p.datos().id("id"))))),
                Map.entry("POST /correo/borrar", new Ruta(Permiso.ADMINISTRAR, p -> hecho(() -> correo.borrar(p.datos().id("id"))))));
    }

    private Object guardarNota(Peticion p) {
        Datos d = p.datos();
        return hecho(() -> agenda.guardarNota(p.usuario().id(), new Nota(d.idOpcional("id"), d.fecha("fecha"), d.hora("desde"), d.hora("hasta"),
                d.textoLibre("titulo", NOMBRE_MAXIMO), d.textoLibre("texto", TEXTO_MAXIMO), d.textoLibre("para", DIRECCIONES_MAXIMO)), LocalDateTime.now(reloj)));
    }

    private Object guardarAnuncio(Peticion p) {
        Datos d = p.datos();
        Anuncio a = new Anuncio(d.idOpcional("id"), d.textoLibre("titulo", NOMBRE_MAXIMO), d.textoLibre("texto", TEXTO_MAXIMO), d.idOpcional("usuario"),
                d.fecha("primer_dia"), d.fecha("ultimo_dia"), d.hora("desde"), d.hora("hasta"));
        return cambiar(p, "GUARDAR_ANUNCIO", a.titulo(), () -> agenda.guardarAnuncio(a));
    }

    private Object guardarTarea(Peticion p) {
        Datos d = p.datos();
        Tarea t = new Tarea(d.idOpcional("id"), d.textoLibre("nombre", NOMBRE_MAXIMO), d.opcion("tipo", Tipo.class), d.si("activa"),
                new Cuando(entre(d, "dia", 1, 7), entre(d, "hora", 0, 23), entre(d, "minuto", 0, 59)), d.opcion("avisar", Avisar.class), d.textoLibre("contacto", DIRECCIONES_MAXIMO),
                new Aviso(d.textoLibre("para", DIRECCIONES_MAXIMO), d.opcion("frecuencia", Frecuencia.class), d.idOpcional("departamento"), d.idOpcional("empleado"),
                        d.idOpcional("vision"), d.opcionOpcional("nivel", Nivel.class), d.numeroOpcional("minimo"), d.numeroOpcional("maximo")), d.idOpcional("programa"), d.idOpcional("transferencia"), null);
        return cambiar(p, "GUARDAR_TAREA", t.nombre(), () -> tareas.guardar(t));
    }

    private Object hacerTarea(Peticion p) {
        registro.anotar(p.usuario().cuenta(), "HACER_TAREA", String.valueOf(p.datos().id("id")));
        var resultado = tareas.hacer(p.datos().id("id"));
        if (!resultado.error().isEmpty()) throw new ErrorUso(resultado.error());
        return Map.of();
    }

    /** La clave no sale nunca. */
    private Object leerCorreo(Peticion p) {
        Servidor s = correo.servidor().orElse(new Servidor(false, "", 587, Seguridad.STARTTLS, "", "", ""));
        return Map.of("servidor", new Servidor(s.activo(), s.servidor(), s.puerto(), s.seguridad(), s.usuario(), "", s.remitente()),
                "seguridades", List.of(Seguridad.values()), "conClave", !s.clave().isEmpty(), "envios", correo.listar());
    }

    private Object guardarCorreo(Peticion p) {
        Datos d = p.datos();
        String clave = d.valores().get("clave") instanceof String s ? s : "";
        Servidor s = new Servidor(d.si("activo"), d.textoLibre("servidor", 200), d.entero("puerto"), d.opcion("seguridad", Seguridad.class),
                d.textoLibre("usuario", 200), clave, d.textoLibre("remitente", 200));
        return cambiar(p, "EDITAR_CORREO", s.servidor(), () -> correo.guardarServidor(s));
    }

    /** Para otros programas. El texto no se interpreta como HTML. */
    private Object enviar(Peticion p) {
        Datos d = p.datos();
        return cambiar(p, "ENVIAR_CORREO", d.texto("para"), () -> correo.encolarTexto(d.texto("para"), d.texto("asunto"), d.texto("texto")));
    }

    private Object cambiar(Peticion p, String accion, Object detalle, Runnable cambio) {
        registro.cambiar(p.usuario().cuenta(), accion, detalle, cambio);
        return Map.of();
    }

    private static Object hecho(Runnable cambio) {
        cambio.run();
        return Map.of();
    }

    private static Integer entre(Datos d, String nombre, int minimo, int maximo) {
        Integer n = d.enteroOpcional(nombre);
        if (n != null && (n < minimo || n > maximo)) throw new ErrorUso("«" + nombre + "» tiene que estar entre " + minimo + " y " + maximo);
        return n;
    }
}
