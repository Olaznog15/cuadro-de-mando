package cuadro.calculo;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ArimaTest {
    private static final double[] COEFICIENTES = {0.05, 0.3, -0.25};

    /** Resultados de la biblioteca que usa bamboobsc. */
    @Test
    void coincideConBamboobscConUnaDiferencia() {
        comprobar(COEFICIENTES, 1, new double[] {56.7, 63.5, 71.5, 65.1}, 65.25685, 60.69495, 62.9007, 62.9007, 62.9007);
        comprobar(COEFICIENTES, 1, new double[] {50, 60}, 60.5, 63.5, 61);
        comprobar(COEFICIENTES, 1, new double[] {67, 61, 57, 60, 72, 71, 80, 55}, 57.0426137453125, 48.888713623437496, 54.217494584375);
        comprobar(new double[] {1, 0, 0}, 1, new double[] {1, 2, 4, 8, 16}, 21, 21, 21);
        comprobar(new double[] {0, 0, 0}, 2, new double[] {10, 20, 35, 20}, 5, -10, -25);
    }

    /** bamboobsc calcula los errores sobre la primera diferencia aunque se pidan más. Aquí, sobre la que se pide. */
    @Test
    void conMasDiferenciasUsaLosErroresDeLaUltima() {
        // Diferencias: 10, 15 y después 5. El único error es 5.
        comprobar(COEFICIENTES, 2, new double[] {50, 60, 75}, 90.25, 107, 122.5);
    }

    @Test
    void necesitaMasValoresQueDiferencias() {
        assertThrows(IllegalArgumentException.class, () -> new Arima(COEFICIENTES, 2).pronosticar(new double[] {1, 2}, 1));
    }

    private static void comprobar(double[] coeficientes, int diferencias, double[] serie, double... esperado) {
        assertArrayEquals(esperado, new Arima(coeficientes, diferencias).pronosticar(serie, esperado.length), 1e-9);
    }
}
