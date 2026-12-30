package cuadro.codigo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.calculo.ErrorFormula;
import cuadro.datos.Base;
import cuadro.programas.Interprete.Acceso;
import cuadro.programas.Lenguaje;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ProcesoAparteTest {
    private static final Map<String, Object> MEDICION = Map.of("target", new BigDecimal("80"), "actual", new BigDecimal("60"));

    @TempDir
    static Path carpeta;
    private static Base base;
    private static ProcesoAparte proceso;

    @BeforeAll
    static void abrir() {
        base = new Base(carpeta.resolve("datos.db"));
        base.ejecutar("INSERT INTO vision (codigo, nombre, contenido) VALUES (?, ?, ?)", "V", "Una", "");
        proceso = new ProcesoAparte(carpeta.resolve("datos.db"), carpeta.resolve("lenguajes"), Duration.ofSeconds(20));
    }

    @AfterAll
    static void cerrar() {
        proceso.close();
        base.close();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            GROOVY    | actual / target * 100                                       | 75
            GROOVY    | actual ÷ target × 100                                       | 75
            GROOVY    | resultado = 1; 5                                            | 1
            GROOVY    | ans = 0.1 + 0.2                                             | 0.3
            GROOVY    | abs(actual - target) + sqrt(16.0)                           | 24
            GROOVY    | if (target == 0) return 0; def r = actual / target; r * 100 | 75
            BEANSHELL | actual / target * 100                                       | 75
            BEANSHELL | ans = Math.max(actual, target); 3                           | 80
            BEANSHELL | if (actual < target) { score = -1; }                        | -1
            PYTHON    | actual / target * 100                                       | 75
            PYTHON    | 1 / 2                                                       | 0.5
            PYTHON    | score = max(actual, target)                                 | 80
            PYTHON    | abs(actual - target)                                        | 20
            """)
    void calculaEnCadaLenguaje(Lenguaje lenguaje, String texto, BigDecimal esperado) {
        proceso.comprobar(lenguaje, texto);
        assertEquals(0, esperado.compareTo((BigDecimal) proceso.ejecutar(lenguaje, texto, MEDICION, Acceso.NINGUNO).valor()));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            GROOVY    | valores.nombre = 'Ñu'; valores.n = valores.n + 1; println 'hola'
            BEANSHELL | valores.put("nombre", "Ñu"); valores.put("n", valores.get("n") + 1); System.out.println("hola");
            PYTHON    | valores['nombre'] = u'Ñu'; valores['n'] = valores['n'] + 1; print 'hola'
            """)
    void devuelveLosCambiosYLoEscrito(Lenguaje lenguaje, String texto) {
        var r = proceso.ejecutar(lenguaje, texto, Map.of("valores", Map.of("nombre", "a", "n", BigDecimal.ONE, "lista", List.of(1L))), Acceso.NINGUNO);
        assertEquals(Map.of("nombre", "Ñu", "n", BigDecimal.TWO, "lista", List.of(BigDecimal.ONE)), r.variables().get("valores"));
        assertEquals("hola", r.salida().strip());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            GROOVY    | def (
            BEANSHELL | x = (
            PYTHON    | x = (
            """)
    void avisaSiEstaMalEscrito(Lenguaje lenguaje, String texto) {
        assertThrows(ErrorFormula.class, () -> proceso.comprobar(lenguaje, texto));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            GROOVY    | throw new Exception('solo en marzo')
            BEANSHELL | throw new Exception("solo en marzo");
            PYTHON    | raise Exception('solo en marzo')
            """)
    void ensenaElMensajeDelCodigo(Lenguaje lenguaje, String texto) {
        proceso.comprobar(lenguaje, texto);
        String mensaje = assertThrows(ErrorFormula.class, () -> proceso.ejecutar(lenguaje, texto, Map.of(), Acceso.NINGUNO)).getMessage();
        assertTrue(mensaje.contains("solo en marzo"), mensaje);
    }

    @Test
    void rExplicaComoInstalarse() {
        assertTrue(assertThrows(ErrorFormula.class, () -> proceso.comprobar(Lenguaje.R, "1")).getMessage().contains("lenguajes"));
    }

    @Test
    void usaLaBaseDeDatosSegunElAcceso() {
        String leer = "new groovy.sql.Sql(conexion).firstRow('SELECT count(*) AS n FROM vision').n";
        assertTrue(((BigDecimal) proceso.ejecutar(Lenguaje.GROOVY, leer, Map.of(), Acceso.LECTURA).valor()).signum() > 0);
        assertThrows(ErrorFormula.class, () -> proceso.ejecutar(Lenguaje.GROOVY, leer, Map.of(), Acceso.NINGUNO));
        String escribir = "conexion.createStatement().executeUpdate(\"UPDATE vision SET nombre = 'Otra'\")";
        assertThrows(ErrorFormula.class, () -> proceso.ejecutar(Lenguaje.GROOVY, escribir, Map.of(), Acceso.LECTURA));
        proceso.ejecutar(Lenguaje.GROOVY, escribir, Map.of(), Acceso.COMPLETO);
        assertEquals("Otra", base.consultar("SELECT nombre FROM vision", r -> r.getString(1)).getFirst());
    }

    @Test
    void sigueFuncionandoTrasUnBucleSinFinOUnCierre() {
        try (ProcesoAparte corto = new ProcesoAparte(carpeta.resolve("datos.db"), carpeta, Duration.ofSeconds(4))) {
            String mensaje = assertThrows(ErrorFormula.class, () -> corto.ejecutar(Lenguaje.GROOVY, "while (true) {}", Map.of(), Acceso.NINGUNO)).getMessage();
            assertEquals("El código tarda más de 4 segundos", mensaje);
            long inicio = System.nanoTime();
            assertThrows(ErrorFormula.class, () -> corto.ejecutar(Lenguaje.GROOVY, "while (true) {}", Map.of(), Acceso.NINGUNO));
            assertTrue(System.nanoTime() - inicio < 1_000_000_000L, "no vuelve a esperar por el mismo código");
            assertThrows(ErrorFormula.class, () -> corto.ejecutar(Lenguaje.GROOVY, "System.exit(0)", Map.of(), Acceso.NINGUNO));
            assertEquals(BigDecimal.TWO, corto.ejecutar(Lenguaje.GROOVY, "1 + 1", Map.of(), Acceso.NINGUNO).valor());
        }
    }
}
