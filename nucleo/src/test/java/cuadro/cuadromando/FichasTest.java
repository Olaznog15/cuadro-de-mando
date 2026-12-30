package cuadro.cuadromando;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.calculo.Frecuencia;
import cuadro.datos.Base;
import cuadro.programas.Interprete;
import cuadro.programas.Programas;
import cuadro.util.ErrorUso;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class FichasTest {
    @TempDir Path carpeta;
    private Base base;
    private Fichas fichas;

    @BeforeEach
    void abrir() {
        base = new Base(carpeta.resolve("prueba.db"));
        Ejemplo.cargarFormula(base);
        Ejemplo.cargarDatos(base);
        fichas = new Fichas(base, new Programas(base, Interprete.NINGUNO));
    }

    @AfterEach
    void cerrar() {
        base.close();
    }

    @ParameterizedTest
    @EnumSource(value = Ficha.class, names = {"EMPLEADO", "TENDENCIA", "AGREGACION", "PROGRAMA", "PLANTILLA", "FORMULARIO", "CUBO", "ANALISIS", "SERVIDOR_ARCHIVOS", "TRANSFERENCIA"}, mode = EnumSource.Mode.EXCLUDE)
    void guardarSinCambiosDejaTodoIgual(Ficha ficha) {
        var antes = fichas.listar(ficha);
        assertFalse(antes.isEmpty());
        for (var fila : antes) fichas.guardar(ficha, (Long) fila.get("id"), "", fila);
        assertEquals(antes, fichas.listar(ficha));
    }

    @Test
    void creaUnCuadroDeMandoDesdeCeroYLoCalcula() {
        long vision = crear(Ficha.VISION, Map.of("nombre", "Nueva"));
        long perspectiva = crear(Ficha.PERSPECTIVA, Map.of("vision", vision, "nombre", "P", "objetivo", n("100"), "minimo", n("50")));
        long objetivo = crear(Ficha.OBJETIVO, Map.of("perspectiva", perspectiva, "nombre", "O", "objetivo", n("100"), "minimo", n("50")));
        long kpi = crear(Ficha.KPI, kpi(objetivo));
        CuadroMando cuadro = new CuadroMando(base, new Programas(base, Interprete.NINGUNO));
        LocalDate dia = LocalDate.of(2026, 1, 1);
        cuadro.medir(kpi, Frecuencia.ANUAL, dia, 2L, null, n("80"), n("60"));
        assertThrows(ErrorUso.class, () -> cuadro.medir(kpi, Frecuencia.ANUAL, dia, 3L, null, n("80"), n("60")));
        var informe = cuadro.informe(vision, new Filtro(Frecuencia.ANUAL, dia, dia, 2L, null));
        assertEquals(0, n("75").compareTo(informe.vision().puntuacion().valor()));
    }

    @Test
    void losCodigosSonUnicosYSeCreanSolos() {
        long id = crear(Ficha.VISION, Map.of("nombre", "Otra"));
        assertEquals("VIS-2", fila(Ficha.VISION, id).get("codigo"));
        assertThrows(ErrorUso.class, () -> fichas.guardar(Ficha.VISION, id, "VIS-1", Map.of("nombre", "Otra")));
        fichas.guardar(Ficha.VISION, id, "PROPIO", Map.of("nombre", "Otra"));
        assertEquals("PROPIO", fila(Ficha.VISION, id).get("codigo"));
    }

    @Test
    void losPesosTienenQueSumarCien() {
        long nuevo = crear(Ficha.KPI, kpi(2));
        assertEquals(n("0"), fila(Ficha.KPI, nuevo).get("peso"));
        assertThrows(ErrorUso.class, () -> fichas.repartirPesos(Ficha.KPI, 2, Map.of(2L, n("50"), 3L, n("50"), nuevo, n("1"))));
        assertThrows(ErrorUso.class, () -> fichas.repartirPesos(Ficha.KPI, 2, Map.of(2L, n("50"), 3L, n("50"))), "falta uno");
        assertThrows(ErrorUso.class, () -> fichas.repartirPesos(Ficha.KPI, 2, Map.of(2L, n("150"), 3L, n("-50"), nuevo, n("0"))));
        fichas.repartirPesos(Ficha.KPI, 2, Map.of(2L, n("33.33"), 3L, n("33.33"), nuevo, n("33.34")));
        assertEquals(n("33.34"), fila(Ficha.KPI, nuevo).get("peso"));
    }

    @Test
    void unKpiInactivoNoCuentaNiEnElInformeNiEnLosPesos() {
        Map<String, Object> kpi = new HashMap<>(fila(Ficha.KPI, 3));
        kpi.put("activo", false);
        fichas.guardar(Ficha.KPI, 3L, "", kpi);
        fichas.repartirPesos(Ficha.KPI, 2, Map.of(2L, n("100")));
        var informe = new CuadroMando(base, new Programas(base, Interprete.NINGUNO)).informe(1, new Filtro(Frecuencia.ANUAL, LocalDate.of(2014, 1, 1), LocalDate.of(2021, 1, 1), null, null));
        assertEquals(1, informe.vision().hijos().getFirst().hijos().get(1).hijos().size());
    }

    @Test
    void unKpiPuedeAdmitirSoloMedicionesGlobales() {
        Map<String, Object> kpi = new HashMap<>(fila(Ficha.KPI, 1));
        kpi.put("por_departamento", false);
        fichas.guardar(Ficha.KPI, 1L, "", kpi);
        CuadroMando cuadro = new CuadroMando(base, new Programas(base, Interprete.NINGUNO));
        assertThrows(ErrorUso.class, () -> cuadro.medir(1, Frecuencia.MES, LocalDate.of(2026, 1, 1), 2L, null, n("1"), n("1")));
        assertTrue(cuadro.kpis().stream().filter(k -> k.id() == 1).findFirst().orElseThrow().departamentos().isEmpty());
    }

    @Test
    void noSeBorraLoQueSeUsa() {
        for (Ficha f : List.of(Ficha.VISION, Ficha.PERSPECTIVA, Ficha.OBJETIVO, Ficha.FORMULA, Ficha.DEPARTAMENTO))
            assertThrows(ErrorUso.class, () -> fichas.borrar(f, 1), f.name());
        fichas.borrar(Ficha.KPI, 1);
        fichas.borrar(Ficha.OBJETIVO, 1);
        assertEquals(40, base.consultar("SELECT count(*) FROM medicion", r -> r.getInt(1)).getFirst());
        assertThrows(ErrorUso.class, () -> fichas.borrar(Ficha.KPI, 1));
    }

    @Test
    void laJerarquiaNoAdmiteCiclos() {
        Map<String, Object> direccion = new HashMap<>(fila(Ficha.DEPARTAMENTO, 1));
        for (long superior : new long[] {1, 2}) {
            direccion.put("superior", List.of(superior));
            assertThrows(ErrorUso.class, () -> fichas.guardar(Ficha.DEPARTAMENTO, 1L, "", direccion));
        }
        assertEquals(List.of(), fila(Ficha.DEPARTAMENTO, 1).get("superior"));
        long jefe = crear(Ficha.EMPLEADO, Map.of("nombre", "Jefatura", "departamento", List.of(1L, 2L)));
        long persona = crear(Ficha.EMPLEADO, Map.of("nombre", "Persona", "superior", List.of(jefe)));
        assertThrows(ErrorUso.class, () -> fichas.guardar(Ficha.EMPLEADO, jefe, "", Map.of("nombre", "Jefatura", "superior", List.of(persona))));
        assertEquals(List.of(1L, 2L), fila(Ficha.EMPLEADO, jefe).get("departamento"));
    }

    @Test
    void validaLosValores() {
        rechaza(Ficha.KPI, kpi(1), "maximo", n("80"));
        rechaza(Ficha.KPI, kpi(1), "minimo", n("80"));
        rechaza(Ficha.KPI, kpi(1), "margen", n("101"));
        rechaza(Ficha.KPI, kpi(1), "agregacion", "OTRA");
        rechaza(Ficha.KPI, kpi(1), "formula", 99L);
        rechaza(Ficha.KPI, kpi(1), "departamento", List.of(99L));
        rechaza(Ficha.KPI, kpi(1), "nombre", null);
        rechaza(Ficha.FORMULA, Map.of("nombre", "F"), "texto", "actual / ");
        rechaza(Ficha.DEPARTAMENTO, Map.of("nombre", "D", "longitud", n("1")), "latitud", n("91"));
        rechaza(Ficha.DEPARTAMENTO, Map.of("nombre", "D"), "latitud", n("41"));
        assertEquals(6, fichas.listar(Ficha.KPI).size());
        assertTrue(crear(Ficha.DEPARTAMENTO, Map.of("nombre", "D", "latitud", n("41.38"), "longitud", n("2.17"))) > 0);
    }

    private void rechaza(Ficha ficha, Map<String, Object> valores, String campo, Object valor) {
        Map<String, Object> cambiados = new HashMap<>(valores);
        cambiados.put(campo, valor);
        assertThrows(ErrorUso.class, () -> crear(ficha, cambiados), campo + " = " + valor);
    }

    private long crear(Ficha ficha, Map<String, Object> valores) {
        return fichas.guardar(ficha, null, "", valores);
    }

    private Map<String, Object> fila(Ficha ficha, long id) {
        return fichas.listar(ficha).stream().filter(f -> f.get("id").equals(id)).findFirst().orElseThrow();
    }

    private static Map<String, Object> kpi(long objetivo) {
        return new HashMap<>(Map.ofEntries(Map.entry("objetivo_estrategico", objetivo), Map.entry("nombre", "K"),
                Map.entry("formula", 1L), Map.entry("agregacion", "AVG_001"), Map.entry("maximo", n("100")),
                Map.entry("objetivo", n("80")), Map.entry("minimo", n("50")), Map.entry("criterio", "MAYOR_MEJOR"),
                Map.entry("comparar_con", "OBJETIVO"), Map.entry("margen", n("0")), Map.entry("activo", true),
                Map.entry("departamento", List.of(2L)), Map.entry("por_departamento", true)));
    }

    private static BigDecimal n(String valor) {
        return new BigDecimal(valor);
    }
}
