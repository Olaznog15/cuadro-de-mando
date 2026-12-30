package cuadro.web;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Clave de acceso que envía otro programa. */
final class Llave {
    private static final String BEARER = "Bearer ";
    private static final String BASIC = "Basic ";

    private Llave() {}

    /** @return null si no envía ninguna. Con «Basic», la clave va en el sitio de la contraseña y el usuario no importa */
    static String de(HttpServletRequest pet) {
        String cabecera = pet.getHeader("Authorization");
        if (cabecera == null) return null;
        if (cabecera.startsWith(BEARER)) return cabecera.substring(BEARER.length()).strip();
        if (!cabecera.startsWith(BASIC)) return "";
        try {
            String datos = new String(Base64.getDecoder().decode(cabecera.substring(BASIC.length()).strip()), StandardCharsets.UTF_8);
            return datos.substring(datos.indexOf(':') + 1);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }
}
