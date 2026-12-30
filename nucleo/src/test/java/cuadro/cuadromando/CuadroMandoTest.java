package cuadro.cuadromando;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.calculo.Frecuencia;
import cuadro.calculo.Puntuacion.Estado;
import cuadro.calculo.Valoracion;
import cuadro.datos.Base;
import cuadro.programas.Interprete;
import cuadro.programas.Programas;
import cuadro.util.ErrorUso;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CuadroMandoTest {
    private static final LocalDate DESDE = LocalDate.of(2014, 1, 1);
    private static final LocalDate HASTA = LocalDate.of(2021, 12, 31);
    @TempDir Path carpeta;
    private Base base;
    private CuadroMando cuadro;

    @BeforeEach
    void abrir() {
        base = new Base(carpeta.resolve("prueba.db"));
        Ejemplo.cargarFormula(base);
        Ejemplo.cargarDatos(base);
        cuadro = new CuadroMando(base, new Programas(base, Interprete.NINGUNO));
    }

    @AfterEach
    void cerrar() {
        base.close();
    }

    @Test
    void daLaPuntuacionDeBamboobscDesdeLaBaseDeDatos() {
        Informe informe = cuadro.informe(1, filtro(null, null));
        assertEquals(0, new BigDecimal("73.015625").compareTo(informe.vision().puntuacion().valor()));
        assertEquals("#97e2ff", informe.vision().color().fondo());
        assertEquals(4, informe.vision().hijos().size());
        assertEquals(8, informe.columnas().size());
        assertEquals(0, new BigDecimal("68.5").compareTo(informe.vision().hijos().getFirst().periodos().get("2014").puntuacion().valor()));
    }

    @Test
    void menorEsMejorSeRefleja() {
        Informe.Nodo cierre = cuadro.informe(1, filtro(null, null)).vision().hijos().get(2).hijos().getFirst().hijos().getFirst();
        assertEquals("Cierre de sedes con pérdidas", cierre.nombre());
        assertEquals(Valoracion.BUENA, cierre.valoracion()); // 75,25 con referencia 100
    }

    @Test
    void elFiltroDeDepartamentoSeAplica() {
        cuadro.medir(1, Frecuencia.ANUAL, LocalDate.of(2020, 5, 5), 2L, null, n("100"), n("40"));
        Informe ventas = cuadro.informe(1, filtro(2L, null));
        assertEquals(0, n("40").compareTo(ventas.vision().puntuacion().valor()));
        Informe personas = cuadro.informe(1, filtro(3L, null)); // solo tiene asignados dos KPI, sin mediciones
        assertEquals(2, personas.vision().hijos().size());
        assertEquals(Estado.SIN_DATOS, personas.vision().puntuacion().estado());
        assertEquals(0, new BigDecimal("73.015625").compareTo(cuadro.informe(1, filtro(null, null)).vision().puntuacion().valor()));
    }

    @Test
    void repetirUnaMedicionLaSustituyeSinPerderDecimales() {
        cuadro.medir(1, Frecuencia.MES, LocalDate.of(2020, 5, 5), null, null, n("100"), n("10"));
        cuadro.medir(1, Frecuencia.MES, LocalDate.of(2020, 5, 9), null, null, n("123456789012.34"), n("20"));
        assertEquals(java.util.List.of("123456789012.34"), base.consultar(
                "SELECT objetivo FROM medicion WHERE frecuencia = 'MES'", r -> r.getString(1)));
    }

    @Test
    void unaFormulaRotaSoloAfectaASuKpi() {
        base.ejecutar("INSERT INTO formula (id, codigo, nombre, texto) VALUES (2, 'ROTA', 'Rota', '1 +')");
        base.ejecutar("UPDATE kpi SET formula = 2 WHERE id = 1");
        Informe.Nodo vision = cuadro.informe(1, filtro(null, null)).vision();
        Informe.Nodo kpi = vision.hijos().getFirst().hijos().getFirst().hijos().getFirst();
        assertEquals(Estado.ERROR, kpi.puntuacion().estado());
        assertNull(kpi.valoracion());
        assertTrue(vision.puntuacion().tieneValor());
    }

    @Test
    void rechazaDatosInexistentes() {
        assertThrows(ErrorUso.class, () -> cuadro.informe(99, filtro(null, null)));
        assertThrows(ErrorUso.class, () -> cuadro.medir(99, Frecuencia.MES, DESDE, null, null, n("1"), n("1")));
        assertThrows(ErrorUso.class, () -> filtro(1L, 1L));
    }

    @Test
    void unaTransaccionFallidaNoDejaRastro() {
        assertThrows(ErrorUso.class, () -> base.transaccion(() -> {
            base.ejecutar("DELETE FROM medicion");
            throw new ErrorUso("fallo");
        }));
        assertEquals(48, base.consultar("SELECT count(*) FROM medicion", r -> r.getInt(1)).getFirst());
    }

    @Test
    void seVuelveAAbrirSinPerderNada() {
        base.close();
        base = new Base(carpeta.resolve("prueba.db"));
        assertEquals(1, new CuadroMando(base, new Programas(base, Interprete.NINGUNO)).visiones().size());
    }

    private static Filtro filtro(Long departamento, Long empleado) {
        return new Filtro(Frecuencia.ANUAL, DESDE, HASTA, departamento, empleado);
    }

    private static BigDecimal n(String valor) {
        return new BigDecimal(valor);
    }
}
