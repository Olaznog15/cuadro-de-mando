package cuadro.web;

import cuadro.seguridad.Permiso;
import java.util.function.Function;

/** @param permiso lo que hace falta para usarla; null si es pública */
record Ruta(Permiso permiso, Function<Peticion, Object> accion) {}
