package cuadro.avisos;

/** Prepara textos para incluirlos en un correo. */
final class Html {
    private Html() {}

    static String texto(Object valor) {
        return String.valueOf(valor).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("\n", "<br>");
    }
}
