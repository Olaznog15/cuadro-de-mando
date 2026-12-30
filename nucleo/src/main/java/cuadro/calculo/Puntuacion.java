package cuadro.calculo;

import java.math.BigDecimal;
import java.util.List;

/**
 * Resultado de un cálculo. Distingue un 0 real de «no hay datos» y de «la fórmula ha fallado».
 *
 * @param cobertura parte del peso, de 0 a 100, que tenía datos válidos
 */
public record Puntuacion(Estado estado, BigDecimal valor, BigDecimal cobertura, List<String> avisos) {
    public enum Estado { CORRECTA, SIN_DATOS, ERROR }

    static final BigDecimal CIEN = BigDecimal.valueOf(100);

    public static Puntuacion correcta(BigDecimal valor, BigDecimal cobertura, List<String> avisos) {
        return new Puntuacion(Estado.CORRECTA, valor, cobertura, List.copyOf(avisos));
    }

    public static Puntuacion sinDatos() {
        return new Puntuacion(Estado.SIN_DATOS, null, BigDecimal.ZERO, List.of());
    }

    public static Puntuacion error(List<String> avisos) {
        return new Puntuacion(Estado.ERROR, null, BigDecimal.ZERO, List.copyOf(avisos));
    }

    public boolean tieneValor() {
        return estado == Estado.CORRECTA;
    }
}
