package cuadro.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;

/** Rechaza peticiones preparadas por otras webs y limita lo que el navegador puede cargar. */
final class FiltroSeguridad extends HttpFilter {
    private static final long serialVersionUID = 1L;
    static final String CABECERA = "X-Cuadro";
    static final String POLITICA = "Content-Security-Policy";
    private static final Set<String> NOMBRES = Set.of("localhost", "127.0.0.1", "[::1]");

    @Override
    protected void doFilter(HttpServletRequest pet, HttpServletResponse res, FilterChain resto)
            throws IOException, ServletException {
        res.setHeader(POLITICA,
                "default-src 'self'; img-src 'self' data:; frame-src 'self' https: blob:; frame-ancestors 'none'; base-uri 'none'; form-action 'self'");
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("Referrer-Policy", "no-referrer");
        // Sin esta comprobación, otra web podría apuntar su propio nombre a este equipo y leer los datos.
        if (!NOMBRES.contains(pet.getServerName())) {
            res.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        boolean cambia = !Set.of("GET", "HEAD").contains(pet.getMethod());
        // Otra web no puede añadir ninguna de estas dos cabeceras.
        boolean cabecera = pet.getHeader(CABECERA) != null || pet.getHeader("Authorization") != null;
        if (cambia && (!cabecera || !origenPropio(pet))) {
            res.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        resto.doFilter(pet, res);
    }

    private static boolean origenPropio(HttpServletRequest pet) {
        String origen = pet.getHeader("Origin");
        return origen == null || origen.equals("http://" + pet.getHeader("Host"));
    }
}
