package cuadro.calculo;

import java.math.BigDecimal;
import java.util.Map;

/** Una fórmula lista para evaluarse. Lanza {@link ErrorFormula} si no se puede calcular. */
@FunctionalInterface
public interface Formula {
    BigDecimal evaluar(Map<String, BigDecimal> variables);
}
