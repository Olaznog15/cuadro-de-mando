package cuadro.web;

import cuadro.calculo.Frecuencia;
import cuadro.calculo.Puntuacion;
import cuadro.cuadromando.CuadroMando;
import cuadro.cuadromando.CuadroMando.Opcion;
import cuadro.cuadromando.Ejemplo;
import cuadro.cuadromando.Fichas;
import cuadro.cuadromando.Filtro;
import cuadro.cuadromando.Informe;
import cuadro.datos.Base;
import cuadro.datos.Registro;
import cuadro.seguridad.Permiso;
import cuadro.seguridad.Usuarios;
import cuadro.seguridad.Usuarios.Usuario;
import cuadro.util.ErrorUso;
import cuadro.util.Json;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/** Direcciones que usa la interfaz. Reciben y devuelven JSON. */
final class Api extends HttpServlet {
    private static final long serialVersionUID = 1L;
    private static final int CUERPO_MAXIMO = 64 * 1024;
    private static final String USUARIO = "usuario";
    private static final String SESION = "sesion";

    /** @param usuario vacío solo en las rutas públicas */
    private record Peticion(HttpServletRequest http, Datos datos, Usuario usuario) {}

    /** @param permiso lo que hace falta para usarla; null si es pública */
    private record Ruta(Permiso permiso, Function<Peticion, Object> accion) {}

    private static final class SinAcceso extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final int codigo;

        SinAcceso(int codigo) {
            this.codigo = codigo;
        }
    }

    private final transient Base base;
    private final transient Usuarios usuarios;
    private final transient CuadroMando cuadro;
    private final transient ApiFichas fichas;
    private final transient Registro registro;
    private final transient Map<String, Ruta> rutas;

    Api(Base base, Usuarios usuarios, CuadroMando cuadro, Fichas fichas, Registro registro) {
        this.base = base;
        this.usuarios = usuarios;
        this.cuadro = cuadro;
        this.fichas = new ApiFichas(base, fichas, registro);
        this.registro = registro;
        this.rutas = Map.ofEntries(
                Map.entry("GET /estado", new Ruta(null, this::estado)),
                Map.entry("POST /configurar", new Ruta(null, this::configurar)),
                Map.entry("POST /entrar", new Ruta(null, this::entrar)),
                Map.entry("POST /salir", new Ruta(null, this::salir)),
                Map.entry("POST /clave", new Ruta(Permiso.VER, this::cambiarClave)),
                Map.entry("GET /opciones", new Ruta(Permiso.VER, this::opciones)),
                Map.entry("GET /informe", new Ruta(Permiso.VER, this::informe)),
                Map.entry("POST /mediciones", new Ruta(Permiso.MEDIR, this::medir)),
                Map.entry("GET /fichas", new Ruta(Permiso.EDITAR, p -> this.fichas.listar(p.datos()))),
                Map.entry("POST /fichas", new Ruta(Permiso.EDITAR, p -> this.fichas.guardar(p.datos(), p.usuario()))),
                Map.entry("POST /fichas/borrar", new Ruta(Permiso.EDITAR, p -> this.fichas.borrar(p.datos(), p.usuario()))),
                Map.entry("POST /pesos", new Ruta(Permiso.EDITAR, p -> this.fichas.repartirPesos(p.datos(), p.usuario()))),
                Map.entry("GET /usuarios", new Ruta(Permiso.ADMINISTRAR, this::listarUsuarios)),
                Map.entry("POST /usuarios", new Ruta(Permiso.ADMINISTRAR, this::crearUsuario)),
                Map.entry("POST /usuarios/activar", new Ruta(Permiso.ADMINISTRAR, this::activarUsuario)));
    }

    @Override
    protected void service(HttpServletRequest pet, HttpServletResponse res) throws IOException {
        int codigo = HttpServletResponse.SC_OK;
        Object respuesta;
        try {
            respuesta = atender(pet);
        } catch (SinAcceso e) {
            codigo = e.codigo;
            respuesta = Map.of("error", codigo == HttpServletResponse.SC_NOT_FOUND ? "No existe" : "Sin permiso");
        } catch (ErrorUso e) {
            codigo = HttpServletResponse.SC_BAD_REQUEST;
            respuesta = Map.of("error", e.getMessage());
        } catch (RuntimeException e) {
            log("Fallo en " + pet.getMethod() + " " + pet.getPathInfo(), e);
            codigo = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
            respuesta = Map.of("error", "Ha ocurrido un error inesperado. Los detalles están en el registro del programa.");
        }
        res.setStatus(codigo);
        res.setContentType("application/json");
        res.setHeader("Cache-Control", "no-store");
        res.getOutputStream().write(Json.escribir(respuesta).getBytes(StandardCharsets.UTF_8));
    }

    private Object atender(HttpServletRequest pet) throws IOException {
        Ruta ruta = rutas.get(pet.getMethod() + " " + pet.getPathInfo());
        if (ruta == null) throw new SinAcceso(HttpServletResponse.SC_NOT_FOUND);
        Usuario usuario = usuarioActual(pet).orElse(null);
        if (ruta.permiso() != null) {
            if (usuario == null) throw new SinAcceso(HttpServletResponse.SC_UNAUTHORIZED);
            if (!usuario.permisos().contains(ruta.permiso())) throw new SinAcceso(HttpServletResponse.SC_FORBIDDEN);
        }
        return ruta.accion().apply(new Peticion(pet, leer(pet), usuario));
    }

    private static Datos leer(HttpServletRequest pet) throws IOException {
        if (pet.getMethod().equals("GET")) {
            Map<String, Object> valores = new LinkedHashMap<>();
            pet.getParameterMap().forEach((nombre, valor) -> valores.put(nombre, valor[0]));
            return new Datos(valores);
        }
        byte[] cuerpo = pet.getInputStream().readNBytes(CUERPO_MAXIMO + 1);
        if (cuerpo.length > CUERPO_MAXIMO) throw new ErrorUso("La petición es demasiado grande");
        try {
            return new Datos(Json.leerObjeto(new String(cuerpo, StandardCharsets.UTF_8)));
        } catch (IllegalArgumentException e) {
            throw new ErrorUso(e.getMessage());
        }
    }

    /** Se consulta en cada petición: desactivar una cuenta o quitarle permisos tiene efecto inmediato. */
    private Optional<Usuario> usuarioActual(HttpServletRequest pet) {
        HttpSession sesion = pet.getSession(false);
        if (sesion == null || !(sesion.getAttribute(USUARIO) instanceof Long id)) return Optional.empty();
        return usuarios.buscar(id).filter(u -> u.activo() && sesion.getAttribute(SESION).equals(u.sesion()));
    }

    private static void abrirSesion(HttpServletRequest pet, Usuario usuario) {
        HttpSession anterior = pet.getSession(false);
        if (anterior != null) anterior.invalidate();
        HttpSession sesion = pet.getSession(true);
        sesion.setAttribute(USUARIO, usuario.id());
        sesion.setAttribute(SESION, usuario.sesion());
    }

    private Object estado(Peticion p) {
        Map<String, Object> estado = new LinkedHashMap<>();
        estado.put("configurado", usuarios.hayUsuarios());
        estado.put("usuario", p.usuario() == null ? null
                : Map.of("nombre", p.usuario().nombre(), "permisos", p.usuario().permisos()));
        return estado;
    }

    private Object configurar(Peticion p) {
        Datos d = p.datos();
        Usuario usuario = base.transaccion(() -> {
            Usuario nuevo = usuarios.crearPrimero(d.texto("cuenta"), d.texto("nombre"), d.texto("clave"));
            Ejemplo.cargarFormula(base);
            if (d.si("ejemplo")) Ejemplo.cargarDatos(base);
            registro.anotar(nuevo.cuenta(), "CONFIGURAR", d.si("ejemplo") ? "Con datos de ejemplo" : "Sin datos");
            return nuevo;
        });
        abrirSesion(p.http(), usuario);
        return Map.of();
    }

    private Object entrar(Peticion p) {
        String cuenta = p.datos().texto("cuenta");
        Optional<Usuario> usuario = usuarios.entrar(cuenta, p.datos().texto("clave"));
        registro.anotar(cuenta.substring(0, Math.min(cuenta.length(), 50)), usuario.isPresent() ? "ENTRAR" : "ENTRADA_FALLIDA", "");
        abrirSesion(p.http(), usuario.orElseThrow(() -> new ErrorUso(
                "La cuenta o la contraseña no son correctas. Tras cinco intentos fallidos, la cuenta se bloquea 15 minutos.")));
        return Map.of();
    }

    private Object salir(Peticion p) {
        HttpSession sesion = p.http().getSession(false);
        if (sesion != null) sesion.invalidate();
        return Map.of();
    }

    private Object cambiarClave(Peticion p) {
        usuarios.cambiarClave(p.usuario().id(), p.datos().texto("actual"), p.datos().texto("nueva"));
        registro.anotar(p.usuario().cuenta(), "CAMBIAR_CLAVE", "");
        abrirSesion(p.http(), usuarios.buscar(p.usuario().id()).orElseThrow());
        return Map.of();
    }

    private Object opciones(Peticion p) {
        return Map.of("visiones", lista(cuadro.visiones()), "departamentos", lista(cuadro.departamentos()),
                "empleados", lista(cuadro.empleados()), "kpis", cuadro.kpis().stream().map(k -> Map.of("id", k.id(),
                        "nombre", k.nombre(), "departamentos", k.departamentos(), "empleados", k.empleados())).toList());
    }

    private static List<Map<String, Object>> lista(List<Opcion> opciones) {
        return opciones.stream().map(o -> Map.<String, Object>of("id", o.id(), "nombre", o.nombre())).toList();
    }

    private Object informe(Peticion p) {
        Datos d = p.datos();
        Informe informe = cuadro.informe(d.id("vision"), new Filtro(d.opcion("frecuencia", Frecuencia.class),
                d.fecha("desde"), d.fecha("hasta"), d.idOpcional("departamento"), d.idOpcional("empleado")));
        return Map.of("columnas", informe.columnas(), "vision", nodo(informe.vision()));
    }

    private static Map<String, Object> nodo(Informe.Nodo n) {
        Map<String, Object> json = resultado(n.puntuacion(), n.color());
        json.put("nombre", n.nombre());
        json.put("peso", n.peso());
        json.put("objetivo", n.objetivo());
        json.put("unidad", n.unidad());
        json.put("valoracion", n.valoracion());
        json.put("periodos", n.periodos().values().stream().map(x -> resultado(x.puntuacion(), x.color())).toList());
        json.put("hijos", n.hijos().stream().map(Api::nodo).toList());
        return json;
    }

    private static Map<String, Object> resultado(Puntuacion p, Informe.Color color) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("estado", p.estado());
        json.put("valor", p.tieneValor() ? p.valor().setScale(2, RoundingMode.HALF_UP) : null);
        json.put("cobertura", p.cobertura().setScale(0, RoundingMode.FLOOR));
        json.put("avisos", p.avisos());
        json.put("texto", color.texto());
        json.put("fondo", color.fondo());
        return json;
    }

    private Object medir(Peticion p) {
        Datos d = p.datos();
        return base.transaccion(() -> {
            cuadro.medir(d.id("kpi"), d.opcion("frecuencia", Frecuencia.class), d.fecha("fecha"),
                    d.idOpcional("departamento"), d.idOpcional("empleado"), d.numero("objetivo"), d.numero("real"));
            registro.anotar(p.usuario().cuenta(), "MEDIR", Json.escribir(d.valores()));
            return Map.of();
        });
    }

    private Object listarUsuarios(Peticion p) {
        return Map.of(
                "usuarios", usuarios.listar().stream().map(u -> Map.of("id", u.id(), "cuenta", u.cuenta(),
                        "nombre", u.nombre(), "activo", u.activo(), "permisos", u.permisos())).toList(),
                "roles", usuarios.roles().stream().map(r -> Map.of("id", r.id(), "nombre", r.nombre())).toList());
    }

    private Object crearUsuario(Peticion p) {
        Datos d = p.datos();
        return base.transaccion(() -> {
            Usuario nuevo = usuarios.crear(d.texto("cuenta"), d.texto("nombre"), d.texto("clave"), d.ids("roles"));
            registro.anotar(p.usuario().cuenta(), "CREAR_USUARIO", nuevo.cuenta());
            return Map.of("id", nuevo.id());
        });
    }

    private Object activarUsuario(Peticion p) {
        Datos d = p.datos();
        return base.transaccion(() -> {
            usuarios.activar(d.id("id"), d.si("activo"));
            registro.anotar(p.usuario().cuenta(), d.si("activo") ? "ACTIVAR_USUARIO" : "DESACTIVAR_USUARIO", String.valueOf(d.id("id")));
            return Map.of();
        });
    }
}
