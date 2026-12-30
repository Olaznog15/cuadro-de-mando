package cuadro.web;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/** Código de otra web, como el que dan X o YouTube. El navegador lo trata como un sitio ajeno: no puede leer nada de esta aplicación. */
record Incrustado(String codigo) {
    void enviar(HttpServletResponse res) throws IOException {
        res.setHeader(FiltroSeguridad.POLITICA,
                "sandbox allow-scripts allow-popups allow-forms; default-src https: data: 'unsafe-inline'; form-action https:; frame-ancestors 'self'");
        res.setContentType("text/html");
        res.setCharacterEncoding("UTF-8");
        res.getWriter().write("<!DOCTYPE html><meta charset=\"utf-8\"><base target=\"_blank\"><style>body{margin:0;font-family:system-ui}</style>" + codigo);
    }
}
