package cuadro.calculo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReglasTest {
    @Test
    void variacionEntrePeriodos() {
        assertEquals(-100, Calculadora.variacion(n(0), n(80)).orElseThrow().intValue()); // bamboobsc: -80
        assertEquals(150, Calculadora.variacion(n(10), n(-20)).orElseThrow().intValue()); // bamboobsc: -150
        assertTrue(Calculadora.variacion(n(50), n(0)).isEmpty()); // bamboobsc: 50
    }

    @Test
    void menorEsMejorSeTieneEnCuenta() { // bamboobsc lo trataba igual que «mayor es mejor»
        assertEquals(Valoracion.BUENA, Valoracion.de(n(10), n(50), Valoracion.Criterio.MENOR_MEJOR, n(0)));
        assertEquals(Valoracion.MALA, Valoracion.de(n(10), n(50), Valoracion.Criterio.MAYOR_MEJOR, n(0)));
        assertEquals(Valoracion.BUENA, Valoracion.de(n(52), n(50), Valoracion.Criterio.CERCANO_MEJOR, n(5)));
        assertEquals(Valoracion.MALA, Valoracion.de(n(53), n(50), Valoracion.Criterio.CERCANO_MEJOR, n(5)));
    }

    @Test
    void periodos() {
        LocalDate f = LocalDate.of(2024, 5, 30);
        assertEquals(LocalDate.of(2024, 5, 22), Frecuencia.SEMANA.inicio(f));
        assertEquals(LocalDate.of(2024, 4, 1), Frecuencia.TRIMESTRE.inicio(f));
        assertEquals(LocalDate.of(2024, 1, 1), Frecuencia.SEMESTRE.inicio(f));
        assertEquals(List.of("2024-T1", "2024-T2"), Frecuencia.TRIMESTRE.columnas(LocalDate.of(2024, 2, 1), LocalDate.of(2024, 6, 30)));
        assertEquals(List.of("2023", "2024"), Frecuencia.ANUAL.columnas(LocalDate.of(2023, 12, 31), LocalDate.of(2024, 1, 1)));
    }

    private static BigDecimal n(int valor) {
        return BigDecimal.valueOf(valor);
    }
}
