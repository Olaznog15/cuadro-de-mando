package cuadro.web;

import cuadro.seguridad.Usuarios.Usuario;
import cuadro.util.ErrorUso;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.UncheckedIOException;

/** @param usuario null solo en las rutas públicas */
record Peticion(HttpServletRequest http, Datos datos, Usuario usuario) {
    private static final int ARCHIVO_MAXIMO = 20 * 1024 * 1024;

    /** El archivo que se sube. Es el cuerpo de la petición; los demás datos van en la dirección. */
    byte[] archivo() {
        try {
            byte[] contenido = http.getInputStream().readNBytes(ARCHIVO_MAXIMO + 1);
            if (contenido.length > ARCHIVO_MAXIMO) throw new ErrorUso("El archivo no puede superar 20 MB");
            return contenido;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
