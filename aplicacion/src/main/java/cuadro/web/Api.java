package cuadro.web;

import cuadro.calculo.Frecuencia;
import cuadro.consultas.Consultas;
import cuadro.cuadromando.Ajustes;
import cuadro.cuadromando.Ajustes.Ajuste;
import cuadro.cuadromando.CuadroMando;
import cuadro.cuadromando.CuadroMando.Opcion;
import cuadro.cuadromando.Ejemplo;
import cuadro.cuadromando.Fichas;
import cuadro.cuadromando.Historico;
import cuadro.datos.Base;
import cuadro.datos.Registro;
import cuadro.programas.Programas;
import cuadro.seguridad.Llaves;
import cuadro.seguridad.Permiso;
import cuadro.seguridad.Usuarios;
import cuadro.seguridad.Usuarios.Usuario;
import cuadro.seguridad.Vista;
import cuadro.util.ErrorUso;
import cuadro.util.Json;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Direcciones que usa la interfaz. Reciben y devuelven JSON. */
final class Api extends HttpServlet {
    private static final long serialVersionUID = 1L;
    private static final int CUERPO_MAXIMO = 1024 * 1024;
    private static final String USUARIO = "usuario";
    private static final String SESION = "sesion";

    static final class SinAcceso extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final int codigo;

        SinAcceso(int codigo) {
            this.codigo = codigo;
        }
    }

    private final transient Base base;
    private final transient Usuarios usuarios;
    private final transient Llaves llaves;
    private final transient CuadroMando cuadro;
    private final transient Registro registro;
    private final transient Map<String, Ruta> rutas;

    /** @param partes rutas de otras partes de la aplicación */
    Api(Base base, Usuarios usuarios, Llaves llaves, Consultas consultas, Fichas guardadas, CuadroMando cuadro, Historico historico, Registro registro, List<Map<String, Ruta>> partes) {
        this.base = base;
        this.usuarios = usuarios;
        this.llaves = llaves;
        this.cuadro = cuadro;
        this.registro = registro;
        ApiFichas fichas = new ApiFichas(base, consultas, guardadas, cuadro, usuarios, registro);
        ApiInformes informes = new ApiInformes(base, usuarios, cuadro, historico, registro);
        ApiUsuarios cuentas = new ApiUsuarios(base, usuarios, cuadro, registro);
        this.rutas = new HashMap<>(Map.ofEntries(
                Map.entry("GET /estado", new Ruta(null, this::estado)),
                Map.entry("POST /configurar", new Ruta(null, this::configurar)),
                Map.entry("POST /entrar", new Ruta(null, this::entrar)),
                Map.entry("POST /salir", new Ruta(null, this::salir)),
                Map.entry("POST /clave", Ruta.enPersona(Permiso.VER, this::cambiarClave)),
                Map.entry("GET /opciones", new Ruta(Permiso.VER, this::opciones)),
                Map.entry("GET /informe", new Ruta(Permiso.VER, informes::informe)),
                Map.entry("POST /tendencias", new Ruta(Permiso.VER, informes::tendencias)),
                Map.entry("GET /historico", new Ruta(Permiso.VER, informes::historico)),
                Map.entry("GET /dafo", new Ruta(Permiso.VER, informes::dafo)),
                Map.entry("POST /dafo", new Ruta(Permiso.EDITAR, informes::guardarDafo)),
                Map.entry("GET /mapa", new Ruta(Permiso.VER, informes::mapa)),
                Map.entry("POST /mapa", new Ruta(Permiso.EDITAR, informes::guardarMapa)),
                Map.entry("GET /adjuntos", new Ruta(Permiso.VER, informes::listarAdjuntos)),
                Map.entry("GET /adjunto", new Ruta(Permiso.VER, informes::leerAdjunto)),
                Map.entry("POST /adjuntos", new Ruta(Permiso.EDITAR, informes::guardarAdjunto)),
                Map.entry("POST /adjuntos/borrar", new Ruta(Permiso.EDITAR, informes::borrarAdjunto)),
                Map.entry("GET /ajustes", new Ruta(Permiso.VER, informes::ajustes)),
                Map.entry("POST /ajustes", new Ruta(Permiso.ADMINISTRAR, informes::guardarAjustes)),
                Map.entry("POST /colores", new Ruta(Permiso.ADMINISTRAR, informes::guardarColores)),
                Map.entry("POST /mediciones", new Ruta(Permiso.MEDIR, this::medir)),
                Map.entry("GET /fichas", new Ruta(Permiso.EDITAR, fichas::listar)),
                Map.entry("POST /fichas", new Ruta(Permiso.EDITAR, fichas::guardar)),
                Map.entry("POST /fichas/borrar", new Ruta(Permiso.EDITAR, fichas::borrar)),
                Map.entry("GET /csv", new Ruta(Permiso.EDITAR, fichas::exportar)),
                Map.entry("POST /csv", new Ruta(Permiso.EDITAR, fichas::importar)),
                Map.entry("GET /pronosticos", new Ruta(Permiso.VER, fichas::pronosticos)),
                Map.entry("GET /pronostico", new Ruta(Permiso.VER, informes::pronostico)),
                Map.entry("POST /pesos", new Ruta(Permiso.EDITAR, p -> fichas.repartirPesos(p.datos(), p.usuario()))),
                Map.entry("GET /usuarios", new Ruta(Permiso.ADMINISTRAR, cuentas::listar)),
                Map.entry("POST /usuarios", new Ruta(Permiso.ADMINISTRAR, cuentas::crear)),
                Map.entry("POST /usuarios/editar", new Ruta(Permiso.ADMINISTRAR, cuentas::editar)),
                Map.entry("POST /usuarios/activar", new Ruta(Permiso.ADMINISTRAR, cuentas::activar)),
                Map.entry("POST /roles", new Ruta(Permiso.ADMINISTRAR, cuentas::guardarRol)),
                Map.entry("POST /roles/borrar", new Ruta(Permiso.ADMINISTRAR, cuentas::borrarRol))));
        partes.forEach(rutas::putAll);
    }

    @Override
    protected void service(HttpServletRequest pet, HttpServletResponse res) throws IOException {
        int codigo = HttpServletResponse.SC_OK;
        Object respuesta;
        try {
            respuesta = hacer(pet.getMethod() + " " + pet.getPathInfo(), pet, () -> leer(pet));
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
        res.setHeader("Cache-Control", "no-store");
        if (respuesta instanceof Archivo archivo) {
            archivo.enviar(res);
            return;
        }
        if (respuesta instanceof Incrustado incrustado) {
            incrustado.enviar(res);
            return;
        }
        res.setContentType("application/json");
        res.getOutputStream().write(Json.escribir(respuesta).getBytes(StandardCharsets.UTF_8));
    }

    @FunctionalInterface
    interface Lector {
        Datos leer() throws IOException;
    }

    /** @param datos se leen después de comprobar que la cuenta puede hacerlo */
    Object hacer(String nombre, HttpServletRequest pet, Lector datos) throws IOException {
        Ruta ruta = rutas.get(nombre);
        if (ruta == null) throw new SinAcceso(HttpServletResponse.SC_NOT_FOUND);
        Usuario usuario = usuarioActual(pet).orElse(null);
        if (ruta.permiso() != null) {
            if (usuario == null) throw new SinAcceso(HttpServletResponse.SC_UNAUTHORIZED);
            if (!usuario.permisos().contains(ruta.permiso()) || ruta.soloEnPersona() && Llave.de(pet) != null) throw new SinAcceso(HttpServletResponse.SC_FORBIDDEN);
        }
        Peticion peticion = new Peticion(pet, datos.leer(), usuario);
        if (usuario == null) return ruta.accion().apply(peticion);
        return ScopedValue.where(Programas.USUARIO, usuario.cuenta()).call(() -> ruta.accion().apply(peticion));
    }

    private static Datos leer(HttpServletRequest pet) throws IOException {
        // Al subir un archivo, el cuerpo es el archivo y los datos van en la dirección.
        if (pet.getMethod().equals("GET") || "application/octet-stream".equals(pet.getContentType())) {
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
        String llave = Llave.de(pet);
        if (llave != null) return llaves.usuario(llave);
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
            Ajustes ajustes = new Ajustes(base);
            if (d.valores().containsKey("idioma")) ajustes.guardar(Map.of(Ajuste.IDIOMA, d.texto("idioma")));
            Ejemplo.traducir(base, ajustes.textos());
            ajustes.guardar(Map.of(Ajuste.NIVELES_PERSONAL, ajustes.textos().traducir(ajustes.leer().get(Ajuste.NIVELES_PERSONAL))));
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

    /** Solo los departamentos y empleados que la cuenta puede consultar. */
    private Object opciones(Peticion p) {
        Vista vista = usuarios.vista(p.usuario());
        return Map.of("visiones", lista(cuadro.visiones()),
                "departamentos", lista(cuadro.departamentos().stream().filter(o -> vista.permite(o.id(), null)).toList()),
                "empleados", cuadro.empleadosConCargo().stream().filter(e -> vista.permite(null, e.id())).map(e -> Map.of("id", e.id(),
                        "nombre", e.nombre(), "cargo", e.cargo(), "departamentos", e.departamentos())).toList(),
                "lugares", cuadro.lugares().stream().filter(l -> vista.permite(l.id(), null)).map(l -> Map.of("id", l.id(),
                        "nombre", l.nombre(), "direccion", l.direccion(), "latitud", l.latitud(), "longitud", l.longitud())).toList(),
                "kpis", cuadro.kpis().stream().map(k -> Map.of("id", k.id(),
                        "nombre", k.nombre(), "departamentos", k.departamentos(), "empleados", k.empleados())).toList());
    }

    static List<Map<String, Object>> lista(List<Opcion> opciones) {
        return opciones.stream().map(o -> Map.<String, Object>of("id", o.id(), "nombre", o.nombre())).toList();
    }

    private Object medir(Peticion p) {
        Datos d = p.datos();
        usuarios.vista(p.usuario()).comprobar(d.idOpcional("departamento"), d.idOpcional("empleado"));
        return base.transaccion(() -> {
            cuadro.medir(d.id("kpi"), d.opcion("frecuencia", Frecuencia.class), d.fecha("fecha"),
                    d.idOpcional("departamento"), d.idOpcional("empleado"), d.numero("objetivo"), d.numero("real"));
            registro.anotar(p.usuario().cuenta(), "MEDIR", Json.escribir(d.valores()));
            return Map.of();
        });
    }
}
