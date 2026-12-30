package cuadro.cuadromando;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.datos.Base;
import cuadro.programas.Interprete;
import cuadro.programas.Programas;
import cuadro.util.ErrorUso;
import cuadro.util.TextoCsv;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CsvTest {
    @TempDir Path carpeta;
    private Base base;
    private Fichas fichas;
    private Csv csv;

    @BeforeEach
    void abrir() {
        base = new Base(carpeta.resolve("prueba.db"));
        Ejemplo.cargarFormula(base);
        Ejemplo.cargarDatos(base);
        fichas = new Fichas(base, new Programas(base, Interprete.NINGUNO));
        csv = new Csv(base, fichas, new CuadroMando(base, new Programas(base, Interprete.NINGUNO)));
    }

    @AfterEach
    void cerrar() {
        base.close();
    }

    @Test
    void loExportadoSeVuelveAImportarIgual() {
        for (Ficha ficha : Ficha.values()) {
            if (fichas.listar(ficha).isEmpty()) continue;
            csv.importar(ficha, csv.exportar(ficha)); // la primera vez puede quitar espacios de los extremos
            var antes = fichas.listar(ficha);
            String texto = csv.exportar(ficha);
            assertEquals(new Csv.Resultado(antes.size(), List.of()), csv.importar(ficha, texto), ficha.name());
            assertEquals(antes, fichas.listar(ficha));
        }
        String mediciones = csv.exportarMediciones((_, _) -> true);
        long antes = contar();
        base.ejecutar("DELETE FROM medicion");
        assertEquals(antes, csv.importarMediciones(mediciones, (_, _) -> { }).guardadas());
        assertEquals(mediciones, csv.exportarMediciones((_, _) -> true));
        assertEquals(1, csv.exportarMediciones((_, _) -> false).lines().count(), "sin permiso no sale ninguna");
    }

    @Test
    void creaFichasNuevasYConservaLasColumnasQueNoVienen() {
        String codigo = (String) fichas.listar(Ficha.PERSPECTIVA).getFirst().get("codigo");
        assertEquals(2, csv.importar(Ficha.PERSPECTIVA, "codigo;nombre;peso\n" + codigo + ";Otra;40\n").guardadas()
                + csv.importar(Ficha.DEPARTAMENTO, "nombre,descripcion\n\"Norte, \"\"A\"\"\",\"dos\nlíneas\"\n").guardadas());
        var cambiada = fichas.listar(Ficha.PERSPECTIVA).getFirst();
        assertEquals("Otra", cambiada.get("nombre"));
        assertEquals(new BigDecimal("40"), cambiada.get("peso"));
        assertEquals(new BigDecimal("100"), cambiada.get("objetivo"));
        var nuevo = fichas.listar(Ficha.DEPARTAMENTO).getLast();
        assertEquals("Norte, \"A\"", nuevo.get("nombre"));
        assertEquals("dos\nlíneas", nuevo.get("descripcion"));
    }

    @Test
    void conUnFalloNoGuardaNadaYDiceDonde() {
        int antes = fichas.listar(Ficha.DEPARTAMENTO).size();
        var r = csv.importar(Ficha.DEPARTAMENTO, "nombre;superior;latitud;longitud\nNorte;;;\n;;;\nSur;NADA;;\nEste;;x;1\nOeste\n");
        assertEquals(0, r.guardadas());
        assertEquals(List.of(2, 3, 4), r.fallos().stream().map(Csv.Fallo::fila).toList(), r.toString());
        assertEquals("No existe el código NADA", r.fallos().getFirst().motivo());
        assertEquals(antes, fichas.listar(Ficha.DEPARTAMENTO).size());
        assertThrows(ErrorUso.class, () -> csv.importar(Ficha.DEPARTAMENTO, "nombre;id\nA;1"));
        assertThrows(ErrorUso.class, () -> csv.importar(Ficha.DEPARTAMENTO, "nombre\n"));
        assertThrows(ErrorUso.class, () -> TextoCsv.leer("a;\"b"));
    }

    @Test
    void pronosticaDesdeElUltimoPeriodoConDatos() {
        csv.importar(Ficha.PRONOSTICO, "codigo;nombre;coeficiente_1;coeficiente_2;coeficiente_3;diferencias;periodos;frecuencia;desde;hasta\n"
                + "P;Ventas;0,05;0,3;-0,25;1;2;ANUAL;2019-01-01;2023-12-31\nQ;Corto;0;0;0;5;2;ANUAL;2019-01-01;2023-12-31");
        var filtro = new Filtro(cuadro.calculo.Frecuencia.ANUAL, java.time.LocalDate.of(2017, 1, 1), java.time.LocalDate.of(2023, 12, 31), null, null);
        var pronosticos = new Pronosticos(base, new CuadroMando(base, new Programas(base, Interprete.NINGUNO)));
        var p = pronosticos.calcular(2, 1, filtro);
        assertEquals(List.of("2017", "2018", "2019", "2020", "2021"), p.reales());
        assertEquals(List.of("2022", "2023"), p.futuras());
        assertTrue(p.lineas().stream().allMatch(l -> l.aviso().isEmpty() && l.futuras().size() == 2), p.toString());
        assertTrue(pronosticos.calcular(3, 1, filtro).lineas().getFirst().aviso().startsWith("Hacen falta al menos 6"));
        base.ejecutar("DELETE FROM medicion WHERE kpi = 1 AND fecha LIKE '2020%'");
        assertTrue(pronosticos.calcular(2, 1, filtro).lineas().stream().anyMatch(l -> l.aviso().equals("Falta la puntuación de 2020")));
    }

    private long contar() {
        return base.consultar("SELECT count(*) FROM medicion", r -> r.getLong(1)).getFirst();
    }
}
