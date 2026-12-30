package cuadro.util;

/** Algo que la persona puede corregir. El mensaje se le muestra tal cual. */
public final class ErrorUso extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public ErrorUso(String mensaje) {
        super(mensaje);
    }
}
