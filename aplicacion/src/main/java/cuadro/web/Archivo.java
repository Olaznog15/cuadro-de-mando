package cuadro.web;

import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/** Archivo que devuelve la API en lugar de JSON. */
record Archivo(String nombre, long largo, Contenido contenido) {
    @FunctionalInterface
    interface Contenido {
        InputStream abrir() throws IOException;
    }

    /** Los únicos que el navegador puede abrir sin descargarlos, porque no pueden ejecutar código. */
    private static final Map<String, String> VISIBLES = Map.of("pdf", "application/pdf", "png", "image/png", "jpg", "image/jpeg",
            "jpeg", "image/jpeg", "gif", "image/gif", "webp", "image/webp", "txt", "text/plain; charset=utf-8");

    Archivo(String nombre, byte[] bytes) {
        this(nombre, bytes.length, () -> new ByteArrayInputStream(bytes));
    }

    static Archivo de(Path ruta) {
        try {
            return new Archivo(ruta.getFileName().toString(), Files.size(ruta), () -> Files.newInputStream(ruta));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    void enviar(HttpServletResponse res) throws IOException {
        String tipo = VISIBLES.get(nombre.substring(nombre.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
        res.setContentType(tipo == null ? "application/octet-stream" : tipo);
        res.setHeader("Content-Disposition", (tipo == null ? "attachment" : "inline") + "; filename*=UTF-8''"
                + URLEncoder.encode(nombre, StandardCharsets.UTF_8).replace("+", "%20"));
        res.setContentLengthLong(largo);
        try (InputStream entrada = contenido.abrir()) {
            entrada.transferTo(res.getOutputStream());
        }
    }
}
