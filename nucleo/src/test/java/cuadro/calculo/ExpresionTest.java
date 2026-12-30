package cuadro.calculo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ExpresionTest {
    private static final Map<String, BigDecimal> DATOS = Map.of("actual", new BigDecimal("50"), "target", new BigDecimal("80"));

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "2 + 3 * 4 | 14", "(2 + 3) * 4 | 20", "10 - 4 - 3 | 3", "-2 * -3 | 6", "8 ÷ 4 × 3 | 6",
        "actual / target * 100 | 62.5", "si(actual > 60 o target = 80, 1, 2) | 1", "si(actual > 60 y target = 80, 1, 2) | 2",
        "si(no actual > 60, 1, 2) | 1", "max(1, actual, 7) | 50", "min(3, 1) | 1", "abs(-4) | 4", "raiz(81) | 9",
        "redondear(2.345, 2) | 2.35", "0.1 + 0.2 | 0.3"})
    void calcula(String formula, BigDecimal esperado) {
        assertEquals(0, esperado.compareTo(new Expresion(formula).evaluar(DATOS)), formula);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "1 +", "(1", "1 2", "1..2", "nada(1)", "System.exit(0)", "si(1, 2)", "abs(1, 2)", "actual; 1"})
    void rechazaLoMalEscrito(String formula) {
        assertThrows(ErrorFormula.class, () -> new Expresion(formula));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1 / 0", "otra + 1", "raiz(-1)", "no_calculable(\"motivo\")"})
    void avisaDeLoQueNoSePuedeCalcular(String formula) {
        assertThrows(ErrorFormula.class, () -> new Expresion(formula).evaluar(DATOS));
    }

    @Test
    void limitaElAnidamiento() {
        assertThrows(ErrorFormula.class, () -> new Expresion("(".repeat(5000) + "1" + ")".repeat(5000)));
        assertThrows(ErrorFormula.class, () -> new Expresion("-".repeat(5000) + "1"));
    }

    @Test
    void siSoloCalculaLaRamaElegida() {
        assertEquals(BigDecimal.ONE, new Expresion("si(1 = 1, 1, 1 / 0)").evaluar(DATOS));
    }
}
