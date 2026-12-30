package cuadro.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;

class TextosTest {
    @Test
    void traduceTambienLasPartes() {
        Textos t = new Textos(Map.of("{0}: {1}", "{0}: {1}", "Fórmula mal escrita. {0}", "Bad formula. {0}", "{0} en la posición {1}", "{0} at {1}",
                "Falta «{0}»", "{0} missing", "No existe «{0}» en «{1}»", "In {1} there is no {0}"));
        assertEquals("Bad formula. ) missing at 3", t.traducir("Fórmula mal escrita. Falta «)» en la posición 3"));
        assertEquals("2026-01-01: a.b* missing", t.traducir("2026-01-01: Falta «a.b*»"));
        assertEquals("In y there is no x", t.traducir("No existe «x» en «y»"));
        assertEquals("Otra cosa", t.traducir("Otra cosa"));
    }
}
