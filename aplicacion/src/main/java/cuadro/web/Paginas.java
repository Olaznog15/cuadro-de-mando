package cuadro.web;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/** Entrega los archivos de la carpeta web incluida en la aplicación. */
final class Paginas extends HttpServlet {
    private static final long serialVersionUID = 1L;
    private static final Map<String, String> TIPOS = Map.of(
            "html", "text/html; charset=utf-8", "css", "text/css; charset=utf-8",
            "js", "text/javascript; charset=utf-8", "json", "application/json", "svg", "image/svg+xml",
            "woff2", "font/woff2");

    @Override
    protected void doGet(HttpServletRequest pet, HttpServletResponse res) throws IOException {
        String ruta = pet.getServletPath().equals("/") ? "/index.html" : pet.getServletPath();
        String tipo = TIPOS.get(ruta.substring(ruta.lastIndexOf('.') + 1));
        try (InputStream archivo = tipo == null || ruta.contains("..") ? null : Paginas.class.getResourceAsStream("/web" + ruta)) {
            if (archivo == null) {
                res.sendError(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            res.setContentType(tipo);
            res.setHeader("Cache-Control", "no-cache");
            archivo.transferTo(res.getOutputStream());
        }
    }
}
