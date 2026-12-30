package cuadro.calculo;

import java.math.BigDecimal;
import java.util.List;
import java.util.TreeSet;

/** Cómo se resumen en uno los resultados de varias mediciones. Los códigos son los de bamboobsc. */
public enum Agregacion {
    AVG_001, AVG_002, SUM_001, SUM_002, MAX_001, MIN_001, CNT_001, CNT_002;

    /** CNT_001 cuenta mediciones, así que no necesita que la fórmula funcione. */
    public boolean usaFormula() {
        return this != CNT_001;
    }

    /** @param valores al menos uno */
    public BigDecimal aplicar(List<BigDecimal> valores) {
        return switch (this) {
            case AVG_001 -> media(valores);
            case AVG_002 -> media(distintos(valores));
            case SUM_001 -> suma(valores);
            case SUM_002 -> suma(distintos(valores));
            case MAX_001 -> valores.stream().reduce(BigDecimal::max).orElseThrow();
            case MIN_001 -> valores.stream().reduce(BigDecimal::min).orElseThrow();
            case CNT_001 -> BigDecimal.valueOf(valores.size());
            case CNT_002 -> BigDecimal.valueOf(distintos(valores).size());
        };
    }

    private static List<BigDecimal> distintos(List<BigDecimal> valores) {
        return List.copyOf(new TreeSet<>(valores)); // compara 60 y 60.0 como iguales
    }

    private static BigDecimal suma(List<BigDecimal> valores) {
        return valores.stream().reduce(BigDecimal.ZERO, (a, b) -> a.add(b, Expresion.PRECISION));
    }

    private static BigDecimal media(List<BigDecimal> valores) {
        return suma(valores).divide(BigDecimal.valueOf(valores.size()), Expresion.PRECISION);
    }
}
