package cuadro.web;

import cuadro.cuadromando.CuadroMando;
import cuadro.datos.Base;
import cuadro.datos.Registro;
import cuadro.seguridad.Permiso;
import cuadro.seguridad.Usuarios;
import cuadro.seguridad.Usuarios.Usuario;
import cuadro.util.ErrorUso;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Parte de la API que administra cuentas y roles. */
final class ApiUsuarios {
    private static final int NOMBRE_MAXIMO = 100;

    private final Base base;
    private final Usuarios usuarios;
    private final CuadroMando cuadro;
    private final Registro registro;

    ApiUsuarios(Base base, Usuarios usuarios, CuadroMando cuadro, Registro registro) {
        this.base = base;
        this.usuarios = usuarios;
        this.cuadro = cuadro;
        this.registro = registro;
    }

    Object listar(Peticion p) {
        return Map.of("usuarios", usuarios.listar().stream().map(ApiUsuarios::usuario).toList(),
                "roles", usuarios.roles().stream().map(r -> Map.of("id", r.id(), "nombre", r.nombre(), "permisos", r.permisos(),
                        "departamentos", r.departamentos(), "empleados", r.empleados())).toList(),
                "permisos", List.of(Permiso.values()), "conDirectorio", usuarios.directorio().conexion().isPresent(),
                "departamentos", Api.lista(cuadro.departamentos()), "empleados", Api.lista(cuadro.empleados()));
    }

    Object crear(Peticion p) {
        Datos d = p.datos();
        return base.transaccion(() -> {
            Usuario nuevo = usuarios.crear(d.texto("cuenta"), d.texto("nombre"), d.texto("clave"), d.ids("roles"));
            registro.anotar(p.usuario().cuenta(), "CREAR_USUARIO", nuevo.cuenta());
            return Map.of("id", nuevo.id());
        });
    }

    Object editar(Peticion p) {
        Datos d = p.datos();
        return base.transaccion(() -> {
            usuarios.editar(d.id("id"), d.texto("nombre"), d.ids("roles"), d.idOpcional("empleado"), d.si("directorio"));
            if (d.valores().get("clave") instanceof String clave && !clave.isEmpty()) usuarios.ponerClave(d.id("id"), clave);
            registro.anotar(p.usuario().cuenta(), "EDITAR_USUARIO", d.id("id") + " roles " + d.ids("roles"));
            return Map.of();
        });
    }

    Object activar(Peticion p) {
        Datos d = p.datos();
        return base.transaccion(() -> {
            usuarios.activar(d.id("id"), d.si("activo"));
            registro.anotar(p.usuario().cuenta(), d.si("activo") ? "ACTIVAR_USUARIO" : "DESACTIVAR_USUARIO", String.valueOf(d.id("id")));
            return Map.of();
        });
    }

    Object guardarRol(Peticion p) {
        Datos d = p.datos();
        List<Permiso> permisos = List.of(Permiso.values()).stream().filter(x -> d.lista("permisos").contains(x.name())).toList();
        if (!permisos.contains(Permiso.VER)) throw new ErrorUso("Un rol necesita al menos el permiso de ver");
        d.texto("nombre");
        return base.transaccion(() -> {
            long id = usuarios.guardarRol(d.idOpcional("id"), d.textoLibre("nombre", NOMBRE_MAXIMO), permisos, d.ids("departamentos"), d.ids("empleados"));
            registro.anotar(p.usuario().cuenta(), "GUARDAR_ROL", id + " " + permisos);
            return Map.of("id", id);
        });
    }

    Object borrarRol(Peticion p) {
        long id = p.datos().id("id");
        return base.transaccion(() -> {
            usuarios.borrarRol(id);
            registro.anotar(p.usuario().cuenta(), "ELIMINAR_ROL", String.valueOf(id));
            return Map.of();
        });
    }

    private static Map<String, Object> usuario(Usuario u) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("id", u.id());
        json.put("cuenta", u.cuenta());
        json.put("nombre", u.nombre());
        json.put("activo", u.activo());
        json.put("roles", u.roles());
        json.put("empleado", u.empleado());
        json.put("directorio", u.directorio());
        return json;
    }
}
