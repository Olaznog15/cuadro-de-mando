package cuadro.calculo;

import java.math.BigDecimal;

/** Compara la puntuación de un KPI con su referencia según lo que se considere mejor. */
public enum Valoracion {
    BUENA, MALA;

    public enum Criterio { MAYOR_MEJOR, MENOR_MEJOR, CERCANO_MEJOR }

    /** @param margen porcentaje admitido alrededor de la referencia; solo se usa con CERCANO_MEJOR */
    public static Valoracion de(BigDecimal valor, BigDecimal referencia, Criterio criterio, BigDecimal margen) {
        boolean buena = switch (criterio) {
            case MAYOR_MEJOR -> valor.compareTo(referencia) >= 0;
            case MENOR_MEJOR -> valor.compareTo(referencia) <= 0;
            case CERCANO_MEJOR -> valor.subtract(referencia).abs()
                    .compareTo(referencia.abs().multiply(margen).movePointLeft(2)) <= 0;
        };
        return buena ? BUENA : MALA;
    }
}
