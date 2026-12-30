package cuadro.codigo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.avisos.Correo;
import cuadro.avisos.Tareas;
import cuadro.avisos.Tareas.Avisar;
import cuadro.avisos.Tareas.Aviso;
import cuadro.avisos.Tareas.Cuando;
import cuadro.avisos.Tareas.Tarea;
import cuadro.avisos.Tareas.Tipo;
import cuadro.calculo.Frecuencia;
import cuadro.calculo.Puntuacion;
import cuadro.cuadromando.CuadroMando;
import cuadro.cuadromando.Ejemplo;
import cuadro.cuadromando.Ficha;
import cuadro.cuadromando.Fichas;
import cuadro.cuadromando.Filtro;
import cuadro.datos.Base;
import cuadro.programas.Programas;
import cuadro.util.ErrorUso;
import cuadro.util.Textos;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** El código dentro del cuadro de mando: fórmulas, cálculos propios y programas que se hacen al guardar. */
class ProgramasTest {
    private static final LocalDate FECHA = LocalDate.of(2030, 1, 1);

    @TempDir
    Path carpeta;
    private Base base;
    private ProcesoAparte proceso;
    private Fichas fichas;
    private CuadroMando cuadro;

    @BeforeEach
    void abrir() {
        base = new Base(carpeta.resolve("datos.db"));
        Ejemplo.cargarFormula(base);
        Ejemplo.cargarDatos(base);
        proceso = new ProcesoAparte(carpeta.resolve("datos.db"), carpeta, Duration.ofSeconds(20));
        Programas programas = new Programas(base, proceso);
        fichas = new Fichas(base, programas);
        cuadro = new CuadroMando(base, programas);
    }

    @AfterEach
    void cerrar() {
        proceso.close();
        base.close();
    }

    @Test
    void unaFormulaYUnCalculoConCodigoPuntuanElKpi() {
        long formula = fichas.guardar(Ficha.FORMULA, null, "", codigo("GROOVY", "actual / kpi.objetivo * 100"));
        long calculo = fichas.guardar(Ficha.AGREGACION, null, "", codigo("PYTHON", "resultado = sum(valores) + len(mediciones) + kpi['minimo']"));
        Map<String, Object> kpi = kpi();
        kpi.put("formula", formula);
        kpi.put("agregacion_propia", calculo);
        kpi.put("objetivo", new BigDecimal("80"));
        kpi.put("minimo", new BigDecimal("50"));
        kpi.put("maximo", new BigDecimal("100"));
        fichas.guardar(Ficha.KPI, 1L, "", kpi);
        cuadro.medir(1, Frecuencia.MES, FECHA, null, null, BigDecimal.TEN, new BigDecimal("40"));
        cuadro.medir(1, Frecuencia.MES, FECHA.plusMonths(1), null, null, BigDecimal.TEN, new BigDecimal("20"));
        assertEquals(0, new BigDecimal("127").compareTo(puntuacion().valor())); // 50 + 25 + 2 mediciones + mínimo 50
        assertThrows(ErrorUso.class, () -> fichas.borrar(Ficha.AGREGACION, calculo), "lo usa un KPI");
    }

    @Test
    void unCalculoQueFallaSoloEstropeaSuKpi() {
        Map<String, Object> kpi = kpi();
        kpi.put("agregacion_propia", fichas.guardar(Ficha.AGREGACION, null, "", codigo("GROOVY", "throw new Exception('no hay bastantes')")));
        fichas.guardar(Ficha.KPI, 1L, "", kpi);
        cuadro.medir(1, Frecuencia.MES, FECHA, null, null, BigDecimal.TEN, BigDecimal.TEN);
        assertEquals(Puntuacion.Estado.ERROR, puntuacion().estado());
        assertTrue(puntuacion().avisos().contains("no hay bastantes"));
    }

    @Test
    void unProgramaCambiaOImpideLoQueSeGuarda() {
        programa("ANTES", "KPI", "valores.descripcion = 'Por ' + usuario; valores.margen = 5; if (valores.unidad == 'mal') throw new Exception('Unidad prohibida')");
        Map<String, Object> kpi = kpi();
        ScopedValue.where(Programas.USUARIO, "ana").run(() -> fichas.guardar(Ficha.KPI, 1L, "", kpi));
        assertEquals("Por ana", kpi().get("descripcion"));
        assertEquals(0, new BigDecimal(5).compareTo((BigDecimal) kpi().get("margen")));
        assertEquals(kpi.get("departamento"), kpi().get("departamento"));
        kpi.put("unidad", "mal");
        assertEquals("El programa «Prueba» no permite guardar. Unidad prohibida",
                assertThrows(ErrorUso.class, () -> fichas.guardar(Ficha.KPI, 1L, "", kpi)).getMessage());
    }

    @Test
    void siFallaElDeDespuesNoSeGuardaNada() {
        programa("DESPUES", "MEDICION", "if (valores.real > 100) throw new Exception('Demasiado')");
        cuadro.medir(1, Frecuencia.DIA, FECHA, null, null, BigDecimal.ONE, BigDecimal.ONE);
        assertThrows(ErrorUso.class, () -> cuadro.medir(1, Frecuencia.DIA, FECHA, null, null, BigDecimal.ONE, new BigDecimal("101")));
        assertEquals("1", base.consultar("SELECT real FROM medicion WHERE frecuencia = 'DIA' AND fecha = ?", r -> r.getString(1), FECHA).getFirst());
    }

    @Test
    void quienNoAdministraNoEscribeCodigo() {
        Fichas limitadas = fichas.sinCodigo();
        assertThrows(ErrorUso.class, () -> limitadas.guardar(Ficha.FORMULA, null, "", codigo("GROOVY", "1")));
        assertThrows(ErrorUso.class, () -> limitadas.guardar(Ficha.AGREGACION, null, "", codigo("PYTHON", "1")));
        assertThrows(ErrorUso.class, () -> limitadas.listar(Ficha.PROGRAMA));
        limitadas.guardar(Ficha.FORMULA, null, "", codigo("SIMPLE", "actual / target"));
    }

    @Test
    void unaTareaHaceUnProgramaYEnviaLoQueDevuelve() {
        long programa = fichas.guardar(Ficha.PROGRAMA, null, "", codigo("GROOVY", "conexion.createStatement().executeUpdate(\"UPDATE vision SET nombre = 'Hecho'\"); println 'Hay ' + 1; '<fin>'"));
        Correo correo = new Correo(base, null, Clock.systemUTC());
        Tareas tareas = new Tareas(base, null, null, correo, proceso, null, null, Clock.systemUTC(), () -> Textos.ESPANOL);
        tareas.guardar(new Tarea(null, "Limpiar", Tipo.PROGRAMA, true, new Cuando(null, 8, 0), Avisar.NUNCA, "",
                new Aviso("ana@example.org", Frecuencia.ANUAL, null, null, null, null, null, null), programa, null, null));
        assertEquals("", tareas.hacer(tareas.listar().getLast().id()).error());
        assertEquals("Hecho", base.consultar("SELECT nombre FROM vision", r -> r.getString(1)).getFirst());
        assertEquals(List.of("Limpiar"), correo.listar().stream().map(e -> e.asunto()).toList());
        fichas.guardar(Ficha.PROGRAMA, programa, "", codigo("PYTHON", "1 / 0"));
        assertTrue(tareas.hacer(tareas.listar().getLast().id()).error().contains("ZeroDivisionError"));
    }

    @Test
    void calculaMilesDeMedicionesSinHacerEsperar() {
        Map<String, Object> kpi = kpi();
        kpi.put("formula", fichas.guardar(Ficha.FORMULA, null, "", codigo("GROOVY", "actual / target * 100")));
        fichas.guardar(Ficha.KPI, 1L, "", kpi);
        base.transaccion(() -> {
            for (int i = 0; i < 1400; i++) cuadro.medir(1, Frecuencia.DIA, FECHA.plusDays(i), null, null, BigDecimal.TEN, BigDecimal.valueOf(i % 10));
            return null;
        });
        long inicio = System.nanoTime();
        cuadro.informe(1, new Filtro(Frecuencia.DIA, FECHA, FECHA.plusDays(1400), null, null));
        long ms = (System.nanoTime() - inicio) / 1_000_000;
        System.out.println("2800 cálculos con código: " + ms + " ms");
        assertTrue(ms < 10_000, ms + " ms");
    }

    private Map<String, Object> kpi() {
        return new HashMap<>(fichas.listar(Ficha.KPI).getFirst());
    }

    private Puntuacion puntuacion() {
        return cuadro.informe(1, new Filtro(Frecuencia.MES, FECHA, FECHA.plusMonths(2), null, null)).vision().hijos().getFirst().hijos().getFirst()
                .hijos().getFirst().puntuacion();
    }

    private void programa(String momento, String sobre, String texto) {
        Map<String, Object> p = codigo("GROOVY", texto);
        p.put("momento", momento);
        p.put("sobre", sobre);
        fichas.guardar(Ficha.PROGRAMA, null, "", p);
    }

    private static Map<String, Object> codigo(String lenguaje, String texto) {
        return new HashMap<>(Map.of("nombre", "Prueba", "lenguaje", lenguaje, "texto", texto));
    }
}
