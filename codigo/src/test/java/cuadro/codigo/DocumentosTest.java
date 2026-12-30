package cuadro.codigo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.calculo.ErrorFormula;
import cuadro.datos.Base;
import cuadro.programas.Interprete.Acceso;
import cuadro.programas.Lenguaje;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Informes en PDF, páginas y cubos. */
class DocumentosTest {
    private static final String INFORME = """
            <jasperReport name="prueba" language="%s" pageWidth="595" pageHeight="842" columnWidth="555" leftMargin="20" rightMargin="20" topMargin="20" bottomMargin="20">
              <parameter name="CODIGO" class="java.lang.String"><description><![CDATA[Código]]></description><defaultValueExpression><![CDATA["V"]]></defaultValueExpression></parameter>
              <parameter name="DESDE" class="java.util.Date"/>
              <parameter name="OCULTO" forPrompting="false" class="java.lang.String"/>
              <query language="sql"><![CDATA[SELECT nombre FROM vision WHERE codigo = $P{CODIGO}]]></query>
              <field name="nombre" class="java.lang.String"/>
              <title height="60">
                <element kind="image" x="0" y="0" width="10" height="10"><expression><![CDATA["punto.png"]]></expression></element>
                <element kind="subreport" x="0" y="20" width="555" height="20"><expression><![CDATA["dentro.jasper"]]></expression><connectionExpression><![CDATA[$P{REPORT_CONNECTION}]]></connectionExpression></element>
              </title>
              <detail><band height="30"><element kind="textField" x="0" y="0" width="555" height="20"><expression><![CDATA[$F{nombre} + " · " + $P{CODIGO}]]></expression></element></band></detail>
            </jasperReport>""";
    private static final String DENTRO = """
            <jasperReport name="dentro" language="groovy" pageWidth="555" pageHeight="100" columnWidth="555" leftMargin="0" rightMargin="0" topMargin="0" bottomMargin="0" whenNoDataType="AllSectionsNoDetail">
              <title height="20"><element kind="staticText" x="0" y="0" width="200" height="20"><text><![CDATA[Interior]]></text></element></title>
            </jasperReport>""";
    private static final String PUNTO = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";
    private static final String CUBO = """
            <Schema name="Mediciones">
              <Cube name="Mediciones">
                <Table name="dato"/>
                <Dimension name="Zona"><Hierarchy hasAll="true"><Level name="Zona" column="zona"/><Level name="Tienda" column="tienda"/></Hierarchy></Dimension>
                <Dimension name="Año"><Hierarchy hasAll="true"><Level name="Año" column="anio" type="Integer"/></Hierarchy></Dimension>
                <Measure name="Ventas" column="ventas" aggregator="sum"/>
                <Measure name="Media" column="ventas" aggregator="avg" formatString="0.0"/>
                <CalculatedMember name="Doble" dimension="Measures"><Formula>[Measures].[Ventas] * 2</Formula></CalculatedMember>
              </Cube>
            </Schema>""";

    @TempDir
    static Path carpeta;
    private static Base base;
    private static ProcesoAparte proceso;

    @BeforeAll
    static void abrir() {
        base = new Base(carpeta.resolve("datos.db"));
        base.ejecutar("INSERT INTO vision (codigo, nombre, contenido) VALUES (?, ?, ?)", "V", "Señal", "");
        base.ejecutar("CREATE TABLE dato (zona TEXT, tienda TEXT, anio INTEGER, ventas REAL)");
        base.ejecutar("INSERT INTO dato VALUES ('Norte', 'A', 2025, 10), ('Norte', 'B', 2026, 20), ('Sur', 'C', 2026, 5)");
        proceso = new ProcesoAparte(carpeta.resolve("datos.db"), carpeta.resolve("lenguajes"), Duration.ofSeconds(60));
    }

    @AfterAll
    static void cerrar() {
        proceso.close();
        base.close();
    }

    @Test
    void preguntaLosParametrosDeUnInforme() {
        assertEquals("[{nombre=CODIGO, descripcion=Código, clase=TEXTO, inicial=V}, {nombre=DESDE, descripcion=, clase=FECHA, inicial=}]",
                hacer(Lenguaje.JASPER, INFORME.formatted("groovy"), Map.of()).toString());
    }

    @Test
    void haceUnPdfConImagenesEInformesInteriores() {
        for (String lenguaje : List.of("groovy", "java")) {
            Object pdf = hacer(Lenguaje.JASPER, INFORME.formatted(lenguaje), Map.of("valores", Map.of("CODIGO", "V", "DESDE", "2026-01-31"),
                    "archivos", Map.of("dentro.jrxml", Base64.getEncoder().encodeToString(DENTRO.getBytes(StandardCharsets.UTF_8)), "punto.png", PUNTO)));
            assertTrue(new String(Base64.getDecoder().decode((String) pdf), StandardCharsets.ISO_8859_1).startsWith("%PDF-"));
        }
        assertThrows(ErrorFormula.class, () -> proceso.comprobar(Lenguaje.JASPER, INFORME.formatted("groovy").replace("$F{nombre}", "$F{otro}")));
    }

    @Test
    void unaPaginaNoDejaPasarHtmlDeLosDatos() {
        assertEquals("<p>&lt;b&gt;Ana&lt;/b&gt; 1.5  A;B;</p>", hacer(Lenguaje.FREEMARKER, "<p>${datos.nombre} ${datos.n} ${datos.falta} <#list datos.lista as x>${x};</#list></p>",
                Map.of("datos", Map.of("nombre", "<b>Ana</b>", "n", new BigDecimal("1.5"), "lista", List.of("A", "B")))));
        assertThrows(ErrorFormula.class, () -> proceso.comprobar(Lenguaje.FREEMARKER, "<#if x>"));
        assertThrows(ErrorFormula.class, () -> hacer(Lenguaje.FREEMARKER, "${\"freemarker.template.utility.Execute\"?new()(\"id\")}", Map.of()));
    }

    @Test
    void analizaUnCubo() {
        String estructura = hacer(Lenguaje.MDX, CUBO, Map.of()).toString();
        for (String parte : List.of("[Measures].[Doble]", "[Zona].[Tienda]", "nombre=Año")) assertTrue(estructura.contains(parte), estructura);
        Map<?, ?> tabla = (Map<?, ?>) hacer(Lenguaje.MDX, CUBO, Map.of("consulta",
                "SELECT {[Measures].[Ventas], [Measures].[Doble]} ON COLUMNS, NON EMPTY CrossJoin([Zona].[Zona].Members, [Año].[Año].Members) ON ROWS FROM [Mediciones]"));
        assertEquals(3, ((List<?>) tabla.get("filas")).size(), tabla.toString());
        assertEquals("[[{valor=10, texto=10}, {valor=20, texto=20}], [{valor=20, texto=20}, {valor=40, texto=40}], [{valor=5, texto=5}, {valor=10, texto=10}]]", tabla.get("celdas").toString());
        assertTrue(tabla.get("filas").toString().contains("conHijos=true"));
        base.ejecutar("UPDATE dato SET ventas = 7 WHERE zona = 'Sur'");
        assertTrue(hacer(Lenguaje.MDX, CUBO, Map.of("consulta", "SELECT [Measures].[Ventas] ON COLUMNS FROM [Mediciones] WHERE [Zona].[Sur]")).toString().contains("texto=7"),
                "usa los datos de ahora, no los de la consulta anterior");
        base.ejecutar("UPDATE dato SET ventas = 5 WHERE zona = 'Sur'");
        String mensaje = assertThrows(ErrorFormula.class, () -> hacer(Lenguaje.MDX, CUBO, Map.of("consulta", "SELECT [Nada] ON COLUMNS FROM [Mediciones]"))).getMessage();
        assertTrue(mensaje.contains("Nada"), mensaje);
    }

    @Test
    void usaLosDatosDeOtraBase() {
        try (Base otra = new Base(carpeta.resolve("otra.db"))) {
            otra.ejecutar("CREATE TABLE dato (zona TEXT, tienda TEXT, anio INTEGER, ventas REAL)");
            otra.ejecutar("INSERT INTO dato VALUES ('Este', 'X', 2024, 99)");
        }
        var fuente = Map.of("url", "jdbc:sqlite:" + carpeta.resolve("otra.db"), "usuario", "", "clave", "", "controladores", carpeta.resolve("controladores").toString());
        assertTrue(hacer(Lenguaje.MDX, CUBO, Map.of("fuente", fuente, "consulta", "SELECT [Zona].[Zona].Members ON COLUMNS FROM [Mediciones]")).toString().contains("Este"));
    }

    private static Object hacer(Lenguaje lenguaje, String texto, Map<String, ?> variables) {
        return proceso.ejecutar(lenguaje, texto, variables, Acceso.LECTURA).valor();
    }
}
