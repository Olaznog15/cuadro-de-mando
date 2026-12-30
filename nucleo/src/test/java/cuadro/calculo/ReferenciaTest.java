package cuadro.calculo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.calculo.Calculadora.Parte;
import cuadro.calculo.Puntuacion.Estado;
import cuadro.util.Json;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Compara el motor con los resultados obtenidos al ejecutar bamboobsc 0.7.8. */
@SuppressWarnings("unchecked")
class ReferenciaTest {
    /** bamboobsc calcula con float, que solo guarda unas siete cifras. */
    private static final double TOLERANCIA = 0.0001;
    private static final Map<String, Formula> FORMULAS = Map.of(
            "F001", new Expresion(recurso("/ejemplo/F001.txt")),
            "F999", new Expresion("raiz(actual / target) * 100"));
    private static Map<String, Object> casos;

    @BeforeAll
    static void leer() {
        casos = (Map<String, Object>) Json.leerObjeto(recurso("/referencia-bamboobsc.json")).get("casos");
    }

    @ParameterizedTest
    @ValueSource(strings = {"anual_AVG_001", "anual_AVG_002", "anual_SUM_001", "anual_SUM_002", "anual_MAX_001",
        "anual_MIN_001", "anual_CNT_001", "anual_CNT_002", "anual_departamento_0001", "mensual_2015"})
    void daElMismoResultadoEnTodosLosNiveles(String caso) {
        comprobarIguales(caso, _ -> true, "");
        Map<String, Object> primero = lista(lista(lista(caso(caso), "perspectivas").getFirst(), "objetivos").getFirst(), "kpis").getFirst();
        for (String periodo : ((Map<String, Object>) primero.get("periodos")).keySet())
            if (periodo.length() == 4) comprobarIguales(caso, m -> String.valueOf(m.fecha().getYear()).equals(periodo), periodo);
    }

    @Test
    void sinDatosNoEsUnCero() {
        assertEquals(Estado.SIN_DATOS, vision(caso("sin_datos"), _ -> true).estado());
    }

    @Test
    void losKpiSinDatosNoHundenLaVision() {
        Puntuacion vision = vision(caso("semestral_dep_0001"), _ -> true); // bamboobsc: 7,56
        assertEquals(60.5, vision.valor().doubleValue(), TOLERANCIA);
        assertEquals(12.5, vision.cobertura().doubleValue(), TOLERANCIA);
    }

    @Test
    void laFormulaQueFallaSeAvisaYNoCuentaComoCero() {
        Puntuacion vision = vision(caso("formula_siempre_falla"), _ -> true); // bamboobsc: 65,33
        assertEquals((59.375 + 71 + 75.25 + 85.375) / 4, vision.valor().doubleValue(), TOLERANCIA);
        assertTrue(vision.cobertura().doubleValue() < 100);
    }

    @Test
    void unosPesosQueNoSumanCienNoInflanElResultado() {
        Puntuacion vision = vision(caso("pesos_suman_180"), _ -> true); // bamboobsc: 78,95
        assertEquals(73.015625, vision.valor().doubleValue(), TOLERANCIA);
    }

    @Test
    void unObjetivoCeroNoDaSeiscientosPorCien() {
        Map<String, Object> kpi = lista(lista(lista(caso("bordes_F001"), "perspectivas").getFirst(), "objetivos").getFirst(), "kpis").getFirst();
        Puntuacion p = kpi(kpi, _ -> true); // bamboobsc: 600
        assertTrue(p.valor().doubleValue() < 600);
        assertTrue(p.avisos().stream().anyMatch(a -> a.contains("El objetivo es 0")), p.avisos().toString());
    }

    private void comprobarIguales(String nombre, Predicate<Medicion> filtro, String periodo) {
        Map<String, Object> caso = caso(nombre);
        for (var perspectiva : lista(caso, "perspectivas")) {
            for (var objetivo : lista(perspectiva, "objetivos")) {
                for (var kpi : lista(objetivo, "kpis")) comparar(kpi, kpi(kpi, filtro), periodo);
                comparar(objetivo, objetivo(objetivo, filtro), periodo);
            }
            comparar(perspectiva, perspectiva(perspectiva, filtro), periodo);
        }
        if (periodo.isEmpty()) comparar((Map<String, Object>) caso.get("vision"), vision(caso, filtro), "");
    }

    private static void comparar(Map<String, Object> esperado, Puntuacion obtenida, String periodo) {
        boolean completa = obtenida.tieneValor() && obtenida.cobertura().compareTo(BigDecimal.valueOf(100)) == 0;
        // Un periodo sin mediciones valía 0 en bamboobsc; ahí el resultado cambia a propósito.
        if (!completa && !periodo.isEmpty()) return;
        assertTrue(completa, "Faltan datos en " + esperado.get("id"));
        Object valor = periodo.isEmpty() ? esperado.get("puntuacion") : ((Map<String, Object>) esperado.get("periodos")).get(periodo);
        assertEquals(((BigDecimal) valor).doubleValue(), obtenida.valor().doubleValue(), TOLERANCIA, esperado.get("id") + " " + periodo);
    }

    private static Puntuacion vision(Map<String, Object> caso, Predicate<Medicion> filtro) {
        return ponderar(lista(caso, "perspectivas"), p -> perspectiva(p, filtro));
    }

    private static Puntuacion perspectiva(Map<String, Object> perspectiva, Predicate<Medicion> filtro) {
        return ponderar(lista(perspectiva, "objetivos"), o -> objetivo(o, filtro));
    }

    private static Puntuacion objetivo(Map<String, Object> objetivo, Predicate<Medicion> filtro) {
        return ponderar(lista(objetivo, "kpis"), k -> kpi(k, filtro));
    }

    private static Puntuacion ponderar(List<Map<String, Object>> hijos, java.util.function.Function<Map<String, Object>, Puntuacion> calculo) {
        return Calculadora.ponderar(hijos.stream().map(h -> new Parte((BigDecimal) h.get("peso"), calculo.apply(h))).toList());
    }

    private static Puntuacion kpi(Map<String, Object> kpi, Predicate<Medicion> filtro) {
        List<Medicion> mediciones = new ArrayList<>();
        for (var m : lista(kpi, "mediciones"))
            mediciones.add(new Medicion(LocalDate.parse((String) m.get("fecha"), DateTimeFormatter.BASIC_ISO_DATE),
                    (BigDecimal) m.get("objetivo"), (BigDecimal) m.get("real")));
        return Calculadora.kpi(FORMULAS.get(kpi.get("formula")), Agregacion.valueOf((String) kpi.get("agregacion")),
                mediciones.stream().filter(filtro).toList());
    }

    private static Map<String, Object> caso(String nombre) {
        return (Map<String, Object>) casos.get(nombre);
    }

    private static List<Map<String, Object>> lista(Map<String, Object> de, String clave) {
        return (List<Map<String, Object>>) de.get(clave);
    }

    private static String recurso(String ruta) {
        try (var entrada = ReferenciaTest.class.getResourceAsStream(ruta)) {
            return new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
