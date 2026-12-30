package cuadro.web;

import cuadro.seguridad.Permiso;
import java.util.function.Function;

/**
 * @param permiso el que hace falta, o null si no hay que entrar
 * @param soloEnPersona si no se puede usar desde otro programa con una clave de acceso
 */
record Ruta(Permiso permiso, Function<Peticion, Object> accion, boolean soloEnPersona) {
    Ruta(Permiso permiso, Function<Peticion, Object> accion) {
        this(permiso, accion, false);
    }

    static Ruta enPersona(Permiso permiso, Function<Peticion, Object> accion) {
        return new Ruta(permiso, accion, true);
    }
}
