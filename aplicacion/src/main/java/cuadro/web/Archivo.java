package cuadro.web;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

/** Archivo que devuelve la API en lugar de JSON. */
record Archivo(String nombre, byte[] bytes) {
    /** Los únicos que el navegador puede abrir sin descargarlos, porque no pueden ejecutar código. */
    private static final Map<String, String> VISIBLES = Map.of("pdf", "application/pdf", "png", "image/png", "jpg", "image/jpeg",
            "jpeg", "image/jpeg", "gif", "image/gif", "webp", "image/webp", "txt", "text/plain; charset=utf-8");

    void enviar(HttpServletResponse res) throws IOException {
        String tipo = VISIBLES.get(nombre.substring(nombre.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
        res.setContentType(tipo == null ? "application/octet-stream" : tipo);
        res.setHeader("Content-Disposition", (tipo == null ? "attachment" : "inline") + "; filename*=UTF-8''"
                + URLEncoder.encode(nombre, StandardCharsets.UTF_8).replace("+", "%20"));
        res.setContentLength(bytes.length);
        res.getOutputStream().write(bytes);
    }
}
