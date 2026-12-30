package cuadro.consultas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.consultas.Consultas.Consulta;
import cuadro.consultas.Consultas.Fuente;
import cuadro.consultas.Consultas.Grafico;
import cuadro.consultas.Consultas.Serie;
import cuadro.cuadromando.Ejemplo;
import cuadro.cuadromando.Espacios;
import cuadro.cuadromando.Espacios.Espacio;
import cuadro.cuadromando.Espacios.Panel;
import cuadro.cuadromando.Espacios.Tipo;
import cuadro.datos.Base;
import cuadro.util.ErrorUso;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ConsultasTest {
    @TempDir Path carpeta;
    private Base base;
    private Consultas consultas;

    @BeforeEach
    void abrir() {
        base = new Base(carpeta.resolve("prueba.db"));
        Ejemplo.cargarFormula(base);
        Ejemplo.cargarDatos(base);
        consultas = new Consultas(base, carpeta.resolve("controladores"));
    }

    @AfterEach
    void cerrar() {
        consultas.close();
        base.close();
    }

    @Test
    void consultaLosDatosDeLaAplicacion() {
        var r = consultas.hacer(null, "SELECT nombre, id * 1.5 AS n, NULL FROM kpi ORDER BY id LIMIT 1");
        assertEquals(List.of("nombre", "n", "NULL"), r.columnas());
        assertEquals(java.util.Arrays.asList("Ventas", new BigDecimal("1.5"), null), r.filas().getFirst());
        assertTrue(consultas.tablas(null).stream().anyMatch(t -> t.startsWith("medicion (id, kpi")));
        assertFalse(consultas.tablas(null).stream().anyMatch(t -> t.startsWith("usuario (")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SELECT clave FROM usuario", "SELECT 1 FROM kpi JOIN \"USUARIO\" u", "WITH a AS (SELECT * FROM main.usuario) SELECT count(*) FROM a",
        "SELECT cuenta FROM usuario WHERE cuenta > 'a'", "SELECT (SELECT max(clave) FROM fuente)", "SELECT 1 WHERE EXISTS (SELECT 1 FROM evaluacion_respuesta)",
        "SELECT texto FROM nota UNION SELECT nombre FROM kpi", "DELETE FROM kpi", "PRAGMA writable_schema = 1", "ATTACH 'otra.db' AS otra",
        "WITH a AS (SELECT 1) DELETE FROM kpi", "SELECT 1; DELETE FROM kpi", "VACUUM INTO 'copia.db'", "SELECT load_extension('x')"})
    void noLeeLoPrivadoNiCambiaNada(String sql) {
        long antes = contar();
        try {
            var r = consultas.hacer(null, sql);
            assertTrue(sql.startsWith("SELECT 1;"), "SQLite solo hace la primera instrucción: " + r);
        } catch (ErrorUso e) {
            // rechazada
        }
        assertEquals(antes, contar());
        assertFalse(Files.exists(Path.of("copia.db")) || Files.exists(Path.of("otra.db")));
    }

    @Test
    void consultaOtraBaseSinCambiarla() throws Exception {
        String url = "jdbc:sqlite:" + carpeta.resolve("otra.db");
        try (var c = DriverManager.getConnection(url); var s = c.createStatement()) {
            s.executeUpdate("CREATE TABLE venta (zona TEXT, total INTEGER)");
            s.executeUpdate("INSERT INTO venta VALUES ('Norte', 5)");
        }
        consultas.guardarFuente(new Fuente(null, "Otra", url, "ana", false), "secreta");
        assertTrue(consultas.fuentes().getFirst().conClave());
        consultas.guardarFuente(new Fuente(1L, "Otra", url, "ana", false), "");
        assertTrue(consultas.fuentes().getFirst().conClave(), "se conserva");
        assertEquals(List.of("venta (zona, total)"), consultas.tablas(1L));
        assertEquals(1, consultas.hacer(1L, "SELECT * FROM venta").filas().size());
        assertThrows(ErrorUso.class, () -> consultas.hacer(1L, "INSERT INTO venta VALUES ('Sur', 1) RETURNING *"));
        assertEquals(1, consultas.hacer(1L, "SELECT * FROM venta").filas().size());
        assertThrows(ErrorUso.class, () -> consultas.guardarFuente(new Fuente(null, "B", "jdbc:postgresql://localhost/x", "", false), ""), "sin controlador");
        assertThrows(ErrorUso.class, () -> consultas.guardarFuente(new Fuente(null, "Otra", url, "", false), ""), "repetida");
    }

    @Test
    void guardaConsultasYEspacios() {
        Consulta c = new Consulta(null, "KPI", null, "SELECT nombre, peso FROM kpi", Grafico.BARRAS, false, List.of(new Serie("nombre", "peso")));
        long id = consultas.guardar(c);
        assertEquals(new Consulta(id, "KPI", null, c.sql(), Grafico.BARRAS, false, c.series()), consultas.listar(true).getFirst());
        assertTrue(consultas.listar(false).isEmpty());
        assertThrows(ErrorUso.class, () -> consultas.hacer(id, false));
        assertThrows(ErrorUso.class, () -> consultas.guardar(c), "repetida");

        Espacios espacios = new Espacios(base);
        List<Panel> paneles = List.of(new Panel(Tipo.CONSULTA, "", 2, id, ""), new Panel(Tipo.WEB, "Noticias", 1, null, "https://example.org/rss"),
                new Panel(Tipo.INCRUSTADO, "Vídeo", 1, null, "<iframe src=\"https://example.org\"></iframe>"));
        long espacio = espacios.guardar(new Espacio(null, "Dirección", "", paneles));
        assertEquals(paneles, espacios.listar().getFirst().paneles());
        assertEquals(paneles.get(2).direccion(), espacios.incrustado(espacio, 2));
        assertThrows(ErrorUso.class, () -> espacios.incrustado(espacio, 1), "no es código");
        assertThrows(ErrorUso.class, () -> consultas.borrar(id));
        assertThrows(ErrorUso.class, () -> espacios.guardar(new Espacio(null, "x", "", List.of(new Panel(Tipo.WEB, "", 1, null, "javascript:alert(1)")))));
        espacios.borrar(espacio);
        consultas.borrar(id);
    }

    @Test
    void enseñaComoMuchoCincoMilFilas() {
        var r = consultas.hacer(null, "WITH RECURSIVE n (i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < 6000) SELECT i FROM n");
        assertEquals(5000, r.filas().size());
        assertTrue(r.cortado());
    }

    private long contar() {
        return base.consultar("SELECT count(*) FROM kpi", r -> r.getLong(1)).getFirst();
    }
}
