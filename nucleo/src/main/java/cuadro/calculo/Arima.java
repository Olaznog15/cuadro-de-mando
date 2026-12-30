package cuadro.calculo;

import java.util.Arrays;

/**
 * Pronóstico ARIMA(0, d, q): diferencia la serie d veces y corrige con los últimos q errores.
 *
 * @param coeficientes peso de cada error anterior, empezando por el más reciente
 * @param diferencias veces que se diferencia la serie
 */
public record Arima(double[] coeficientes, int diferencias) {
    /** @param serie tiene que tener más valores que diferencias */
    public double[] pronosticar(double[] serie, int periodos) {
        if (serie.length <= diferencias) throw new IllegalArgumentException("Serie demasiado corta");
        double[] ultimos = new double[diferencias]; // último valor de la serie y de cada diferencia
        double[] actual = serie;
        for (int d = 0; d < diferencias; d++) {
            ultimos[d] = actual[actual.length - 1];
            actual = diferenciar(actual);
        }
        double[] errores = new double[actual.length + periodos]; // los de los periodos futuros valen 0
        for (int i = 0; i < actual.length; i++) errores[i] = actual[i] - correccion(errores, i);
        double[] pronostico = new double[periodos];
        for (int i = 0; i < periodos; i++) {
            double valor = correccion(errores, actual.length + i);
            for (int d = diferencias - 1; d >= 0; d--) {
                ultimos[d] += valor;
                valor = ultimos[d];
            }
            pronostico[i] = valor;
        }
        return pronostico;
    }

    private double correccion(double[] errores, int posicion) {
        double suma = 0;
        for (int j = 0; j < coeficientes.length && j < posicion; j++) suma += coeficientes[j] * errores[posicion - 1 - j];
        return suma;
    }

    private static double[] diferenciar(double[] serie) {
        double[] salto = Arrays.copyOfRange(serie, 1, serie.length);
        for (int i = 0; i < salto.length; i++) salto[i] -= serie[i];
        return salto;
    }
}
