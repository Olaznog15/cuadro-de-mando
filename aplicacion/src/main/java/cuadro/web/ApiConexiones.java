package cuadro.web;

import cuadro.archivos.Transferencias;
import cuadro.datos.Registro;
import cuadro.seguridad.Directorio.Conexion;
import cuadro.seguridad.Llaves;
import cuadro.seguridad.Permiso;
import cuadro.seguridad.Usuarios;
import java.util.Map;

/** Parte de la API que une la aplicación con otros programas y servidores, y enseña lo que se ha hecho. */
final class ApiConexiones {
    private static final int TEXTO_MAXIMO = 500;

    private final Usuarios usuarios;
    private final Llaves llaves;
    private final Transferencias transferencias;
    private final Registro registro;

    ApiConexiones(Usuarios usuarios, Llaves llaves, Transferencias transferencias, Registro registro) {
        this.usuarios = usuarios;
        this.llaves = llaves;
        this.transferencias = transferencias;
        this.registro = registro;
    }

    Map<String, Ruta> rutas() {
        return Map.of(
                "GET /llaves", Ruta.enPersona(Permiso.ADMINISTRAR, _ -> Map.of("llaves", llaves.listar(), "cuentas", usuarios.listar().stream()
                        .filter(u -> u.activo()).map(u -> Map.of("id", u.id(), "nombre", u.cuenta())).toList())),
                "POST /llaves", Ruta.enPersona(Permiso.ADMINISTRAR, this::crearLlave),
                "POST /llaves/borrar", Ruta.enPersona(Permiso.ADMINISTRAR, p -> cambiar(p, "ELIMINAR_LLAVE", p.datos().id("id"), () -> llaves.borrar(p.datos().id("id")))),
                "GET /directorio", new Ruta(Permiso.ADMINISTRAR, _ -> leerDirectorio()),
                "POST /directorio", Ruta.enPersona(Permiso.ADMINISTRAR, this::guardarDirectorio),
                "POST /directorio/probar", Ruta.enPersona(Permiso.ADMINISTRAR, p -> Map.of("nombre", usuarios.probarDirectorio(p.datos().texto("cuenta"), p.datos().texto("clave")))),
                "POST /servidores/probar", new Ruta(Permiso.ADMINISTRAR, p -> Map.of("archivos", transferencias.probar(p.datos().id("id")).size())),
                "POST /transferencias/hacer", new Ruta(Permiso.ADMINISTRAR, this::transferir),
                "GET /registro", new Ruta(Permiso.ADMINISTRAR, p -> Map.of("apuntes", registro.listar(p.datos().textoLibre("buscar", TEXTO_MAXIMO), p.datos().idOpcional("antes")))));
    }

    private Object crearLlave(Peticion p) {
        Datos d = p.datos();
        String clave = llaves.crear(d.textoLibre("nombre", 100), d.id("usuario"));
        registro.anotar(p.usuario().cuenta(), "CREAR_LLAVE", d.texto("nombre"));
        return Map.of("clave", clave);
    }

    /** La clave no sale nunca. */
    private Object leerDirectorio() {
        Conexion c = usuarios.directorio().conexion().orElse(new Conexion(false, "", "", "", "", "(&(objectClass=person)(sAMAccountName={0}))", "", null));
        return Map.of("conexion", new Conexion(c.activo(), c.url(), c.cuenta(), "", c.bases(), c.filtro(), c.directa(), c.rol()),
                "conClave", !c.clave().isEmpty(), "guardada", !c.url().isEmpty(),
                "roles", usuarios.roles().stream().map(r -> Map.of("id", r.id(), "nombre", r.nombre())).toList());
    }

    private Object guardarDirectorio(Peticion p) {
        Datos d = p.datos();
        String clave = d.valores().get("clave") instanceof String s ? s : "";
        Conexion c = new Conexion(d.si("activo"), d.textoLibre("url", TEXTO_MAXIMO), d.textoLibre("cuenta", TEXTO_MAXIMO), clave, d.textoLibre("bases", 2000),
                d.textoLibre("filtro", TEXTO_MAXIMO), d.textoLibre("directa", TEXTO_MAXIMO), d.idOpcional("rol"));
        return cambiar(p, "EDITAR_DIRECTORIO", c.url(), () -> usuarios.directorio().guardar(c));
    }

    private Object transferir(Peticion p) {
        long id = p.datos().id("id");
        registro.anotar(p.usuario().cuenta(), "HACER_TRANSFERENCIA", String.valueOf(id));
        return Map.of("resultado", transferencias.hacer(id));
    }

    private Object cambiar(Peticion p, String accion, Object detalle, Runnable cambio) {
        registro.cambiar(p.usuario().cuenta(), accion, detalle, cambio);
        return Map.of();
    }
}
