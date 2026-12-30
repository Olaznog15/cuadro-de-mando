package cuadro.calculo;

/** La fórmula está mal escrita o no se puede calcular con los datos recibidos. */
public final class ErrorFormula extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public ErrorFormula(String mensaje) {
        super(mensaje);
    }
}
