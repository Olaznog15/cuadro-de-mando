package cuadro.cuadromando;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.calculo.Frecuencia;
import cuadro.calculo.Puntuacion.Estado;
import cuadro.cuadromando.Ajustes.Ajuste;
import cuadro.cuadromando.Ajustes.Tramo;
import cuadro.cuadromando.Estrategia.Celda;
import cuadro.cuadromando.Estrategia.Flecha;
import cuadro.cuadromando.Estrategia.Posicion;
import cuadro.cuadromando.Estrategia.Tipo;
import cuadro.cuadromando.Historico.Nivel;
import cuadro.datos.Base;
import cuadro.programas.Interprete;
import cuadro.programas.Programas;
import cuadro.util.ErrorUso;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InformesTest {
    private static final LocalDate HOY = LocalDate.of(2021, 6, 15);
    @TempDir Path carpeta;
    private Base base;
    private CuadroMando cuadro;
    private Historico historico;

    @BeforeEach
    void abrir() {
        base = new Base(carpeta.resolve("prueba.db"));
        Ejemplo.cargarFormula(base);
        Ejemplo.cargarDatos(base);
        cuadro = new CuadroMando(base, new Programas(base, Interprete.NINGUNO));
        historico = new Historico(base, cuadro);
    }

    @AfterEach
    void cerrar() {
        base.close();
    }

    @Test
    void comparaDosPeriodos() { // Ventas: 57 en 2021 y 61 en 2020
        var c = new Tendencias(base, cuadro).comparar(1, anio(2021), anio(2020));
        assertEquals(List.of("2020 → 2021"), c.columnas());
        assertEquals(6, c.lineas().size());
        var ventas = c.lineas().getFirst();
        assertEquals("-6.56", ventas.cambio().valor().setScale(2, java.math.RoundingMode.HALF_UP).toString());
        assertEquals(ventas.cambio(), ventas.columnas().getFirst());
    }

    @Test
    void cadaKpiPuedeTenerSuFormulaDeTendencia() {
        base.ejecutar("INSERT INTO tendencia (id, codigo, nombre, texto) VALUES (1, 'T', 'Diferencia', 'cv - anterior')");
        base.ejecutar("UPDATE kpi SET tendencia = 1 WHERE id = 1");
        var c = new Tendencias(base, cuadro).comparar(1, anio(2021), anio(2020));
        assertEquals(0, new BigDecimal("-4").compareTo(c.lineas().getFirst().cambio().valor()));
    }

    @Test
    void sinDatosAnterioresNoHayCambio() {
        var dosAnios = new Filtro(Frecuencia.ANUAL, LocalDate.of(2000, 1, 1), LocalDate.of(2001, 12, 31), null, null);
        var c = new Tendencias(base, cuadro).comparar(1, anio(2021), dosAnios);
        assertTrue(c.columnas().isEmpty(), "un año no se puede comparar columna a columna con dos");
        assertEquals(Estado.SIN_DATOS, c.lineas().getFirst().cambio().estado());
    }

    @Test
    void elHistoricoDejaHuecosYNoCeros() {
        historico.guardar(HOY, 365);
        base.ejecutar("UPDATE medicion SET real = '100' WHERE kpi = 1 AND fecha = '2021-01-01'");
        historico.guardar(HOY, 365); // el mismo día se actualiza
        var series = historico.leer(1, Nivel.KPI, Frecuencia.ANUAL, null, null, HOY.plusDays(1));
        assertEquals(6, series.size());
        var ventas = series.getFirst().valores();
        assertEquals(Historico.DIAS, ventas.size());
        assertNull(ventas.getLast());
        assertEquals(new BigDecimal("100.00"), ventas.get(Historico.DIAS - 2));
        assertEquals(1, historico.leer(1, Nivel.VISION, Frecuencia.ANUAL, null, null, HOY).size());
        assertTrue(historico.leer(1, Nivel.VISION, Frecuencia.MES, null, null, HOY).isEmpty());
        historico.guardar(HOY.plusDays(40), 31);
        assertTrue(historico.leer(1, Nivel.KPI, Frecuencia.ANUAL, null, null, HOY).isEmpty(), "lo antiguo se borra");
    }

    @Test
    void elDafoSeGuardaPorDepartamento() {
        var estrategia = new Estrategia(base);
        estrategia.guardarDafo(1, null, List.of(new Celda(1, Tipo.FORTALEZA, "Marca"), new Celda(1, Tipo.AMENAZA, " ")));
        estrategia.guardarDafo(1, 2L, List.of(new Celda(1, Tipo.FORTALEZA, "Equipo")));
        assertEquals(List.of(new Celda(1, Tipo.FORTALEZA, "Marca")), estrategia.dafo(1, null).celdas());
        estrategia.guardarDafo(1, null, List.of(new Celda(1, Tipo.FORTALEZA, "")));
        assertTrue(estrategia.dafo(1, null).celdas().isEmpty());
        assertEquals("Equipo", estrategia.dafo(1, 2L).celdas().getFirst().texto());
        assertThrows(ErrorUso.class, () -> estrategia.guardarDafo(1, null, List.of(new Celda(99, Tipo.FORTALEZA, "x"))));
    }

    @Test
    void elMapaRecuerdaPosicionesYFlechas() {
        var estrategia = new Estrategia(base);
        assertNull(estrategia.mapa(1).objetivos().getFirst().x());
        estrategia.guardarMapa(1, List.of(new Posicion(1, 10, 20)), List.of(new Flecha(2, 1), new Flecha(2, 1)));
        assertEquals(20, estrategia.mapa(1).objetivos().getFirst().y());
        assertEquals(List.of(new Flecha(2, 1)), estrategia.mapa(1).flechas());
        estrategia.guardarMapa(1, List.of(), List.of());
        assertTrue(estrategia.mapa(1).flechas().isEmpty());
        assertThrows(ErrorUso.class, () -> estrategia.guardarMapa(1, List.of(), List.of(new Flecha(1, 1))));
    }

    @Test
    void losAdjuntosSeGuardanSinCambios() {
        var adjuntos = new Adjuntos(base, Ficha.KPI);
        byte[] bytes = {0, -1, 39, 10};
        adjuntos.guardar(1, "a.bin", bytes);
        long id = adjuntos.listar().getFirst().id();
        assertArrayEquals(bytes, adjuntos.leer(id).bytes());
        assertThrows(ErrorUso.class, () -> adjuntos.guardar(99, "a", bytes));
        adjuntos.borrar(id);
        assertThrows(ErrorUso.class, () -> adjuntos.leer(id));
    }

    @Test
    void losColoresYTextosSePuedenCambiar() {
        var ajustes = new Ajustes(base);
        ajustes.guardarColores(List.of(new Tramo(50, "#000000", "#00ff00")));
        assertEquals("#00ff00", cuadro.informe(1, anio(2021)).vision().color().fondo());
        assertThrows(ErrorUso.class, () -> ajustes.guardarColores(List.of()));
        assertThrows(ErrorUso.class, () -> ajustes.guardarColores(List.of(new Tramo(0, "rojo", "#ffffff"))));
        ajustes.guardar(Map.of(Ajuste.TITULO_KPI, "Indicador"));
        assertEquals("Indicador", ajustes.leer().get(Ajuste.TITULO_KPI));
        assertThrows(ErrorUso.class, () -> ajustes.guardar(Map.of(Ajuste.DIAS_HISTORICO, "5")));
    }

    private static Filtro anio(int anio) {
        return new Filtro(Frecuencia.ANUAL, LocalDate.of(anio, 1, 1), LocalDate.of(anio, 12, 31), null, null);
    }
}
