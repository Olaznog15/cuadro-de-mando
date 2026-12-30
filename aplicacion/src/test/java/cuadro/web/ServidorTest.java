package cuadro.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.util.Json;
import java.net.CookieManager;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Prueba la aplicación completa, con su servidor y su base de datos. */
class ServidorTest {
    private static final String CLAVE = "una clave larga";
    private static final String INFORME = "informe?vision=1&frecuencia=ANUAL&desde=2014-01-01&hasta=2021-12-31";
    @TempDir Path carpeta;
    private Servidor servidor;
    private HttpClient ana;

    @BeforeEach
    void abrir() throws Exception {
        servidor = new Servidor(carpeta, 0, Clock.systemUTC());
        ana = navegador();
        assertEquals(200, enviar(ana, "configurar", Map.of("cuenta", "ana", "nombre", "Ana", "clave", CLAVE, "ejemplo", true)).statusCode());
    }

    @AfterEach
    void cerrar() {
        servidor.close();
    }

    @Test
    void enseniaElInforme() throws Exception {
        var respuesta = pedir(ana, INFORME);
        assertEquals(200, respuesta.statusCode());
        assertTrue(respuesta.body().contains("\"valor\":73.02"), respuesta.body());
    }

    @Test
    void sinEntrarNoSeVeNada() throws Exception { // en bamboobsc la API lo devolvía todo
        for (String ruta : new String[] {INFORME, "opciones", "usuarios"})
            assertEquals(401, pedir(navegador(), ruta).statusCode(), ruta);
        assertEquals(401, enviar(navegador(), "mediciones", Map.of()).statusCode());
    }

    @Test
    void cadaRolSoloHaceLoSuyo() throws Exception {
        assertEquals(200, enviar(ana, "usuarios", Map.of("cuenta", "eva", "nombre", "Eva", "clave", CLAVE, "roles", List.of(3))).statusCode());
        HttpClient eva = navegador();
        assertEquals(200, enviar(eva, "entrar", Map.of("cuenta", "eva", "clave", CLAVE)).statusCode());
        assertEquals(200, pedir(eva, INFORME).statusCode());
        assertEquals(403, pedir(eva, "usuarios").statusCode());
        assertEquals(403, enviar(eva, "mediciones", Map.of()).statusCode());
        assertEquals(403, pedir(eva, "fichas?tipo=KPI").statusCode());
        assertEquals(403, enviar(eva, "fichas", Map.of()).statusCode());
        assertEquals(200, enviar(ana, "usuarios/activar", Map.of("id", 2, "activo", false)).statusCode());
        assertEquals(401, pedir(eva, INFORME).statusCode(), "desactivar cierra la sesión abierta");
    }

    @Test
    void guardaMedicionesYExplicaLosErrores() throws Exception {
        var datos = Map.<String, Object>of("kpi", "1", "frecuencia", "MES", "fecha", "2026-03-15", "objetivo", "100", "real", "72,5");
        assertEquals(200, enviar(ana, "mediciones", datos).statusCode());
        assertTrue(pedir(ana, "informe?vision=1&frecuencia=MES&desde=2026-03-20&hasta=2026-03-31").body().contains("72.5"));
        var mal = enviar(ana, "mediciones", Map.of("kpi", "1", "frecuencia", "MES", "fecha", "2026-02-31", "objetivo", "1", "real", "1"));
        assertEquals(400, mal.statusCode());
        assertTrue(mal.body().contains("Fecha no válida"));
    }

    @Test
    void creaYEditaFichas() throws Exception {
        var creada = enviar(ana, "fichas", Map.of("tipo", "PERSPECTIVA", "valores",
                Map.of("vision", "1", "nombre", "<b>Nueva</b>", "objetivo", "100", "minimo", "12,5")));
        assertEquals("{\"id\":5}", creada.body());
        assertTrue(pedir(ana, "fichas?tipo=PERSPECTIVA").body().contains("\"minimo\":12.5,\"peso\":0"));
        assertEquals(400, enviar(ana, "pesos", Map.of("tipo", "PERSPECTIVA", "padre", 1, "pesos", Map.of("5", "100"))).statusCode());
        assertEquals(200, enviar(ana, "pesos", Map.of("tipo", "PERSPECTIVA", "padre", 1, "pesos",
                Map.of("1", "20", "2", "20", "3", "20", "4", "20", "5", "20"))).statusCode());
        assertEquals(200, enviar(ana, "fichas/borrar", Map.of("tipo", "PERSPECTIVA", "id", 5)).statusCode());
        var enUso = enviar(ana, "fichas/borrar", Map.of("tipo", "PERSPECTIVA", "id", 1));
        assertEquals(400, enUso.statusCode());
        assertTrue(enUso.body().contains("dependen"), enUso.body());
        assertEquals(200, enviar(ana, "fichas", Map.of("tipo", "KPI", "id", 1, "valores", Map.ofEntries(Map.entry("objetivo_estrategico", 1),
                Map.entry("nombre", "Ventas"), Map.entry("formula", 1), Map.entry("tendencia", ""), Map.entry("agregacion", "AVG_001"),
                Map.entry("maximo", 100), Map.entry("objetivo", 70), Map.entry("minimo", 30), Map.entry("criterio", "MAYOR_MEJOR"),
                Map.entry("comparar_con", "OBJETIVO"), Map.entry("margen", 0), Map.entry("activo", true)))).statusCode());
        assertEquals(400, enviar(ana, "fichas", Map.of("tipo", "OTRA", "valores", Map.of())).statusCode());
        assertEquals(400, enviar(ana, "fichas", Map.of("tipo", "VISION", "valores", Map.of("nombre", " "))).statusCode());
    }

    @Test
    void guardaYEntregaArchivos() throws Exception {
        byte[] bytes = {1, 0, -1};
        assertEquals(200, adjuntar("kpi=1&nombre=plan%20a%C3%B1o.html", bytes));
        var lista = pedir(ana, "adjuntos").body();
        assertTrue(lista.contains("plan año.html"), lista);
        var respuesta = ana.send(HttpRequest.newBuilder(uri("adjunto?id=1")).build(), HttpResponse.BodyHandlers.ofByteArray());
        org.junit.jupiter.api.Assertions.assertArrayEquals(bytes, respuesta.body());
        assertTrue(respuesta.headers().firstValue("Content-Disposition").orElseThrow().startsWith("attachment"), "un HTML nunca se abre dentro de la aplicación");
        assertEquals("application/octet-stream", respuesta.headers().firstValue("Content-Type").orElseThrow());
        assertEquals(400, adjuntar("kpi=1&nombre=grande", new byte[20 * 1024 * 1024 + 1]));
        assertEquals(400, adjuntar("kpi=99&nombre=a", bytes));
    }

    @Test
    void losLimitesDelRolSeComprueban() throws Exception {
        assertEquals(200, enviar(ana, "roles", Map.of("nombre", "Ventas", "permisos", List.of("VER", "MEDIR"), "departamentos", List.of(2), "empleados", List.of())).statusCode());
        assertEquals(200, enviar(ana, "usuarios", Map.of("cuenta", "eva", "nombre", "Eva", "clave", CLAVE, "roles", List.of(4))).statusCode());
        HttpClient eva = navegador();
        enviar(eva, "entrar", Map.of("cuenta", "eva", "clave", CLAVE));
        assertEquals(200, pedir(eva, INFORME + "&departamento=2").statusCode());
        assertEquals(400, pedir(eva, INFORME + "&departamento=1").statusCode());
        assertTrue(!pedir(eva, "opciones").body().contains("Dirección"));
        assertEquals(400, pedir(eva, "dafo?vision=1&departamento=1").statusCode());
        assertEquals(400, enviar(eva, "mediciones", Map.of("kpi", 1, "frecuencia", "MES", "fecha", "2026-01-01", "departamento", 1, "objetivo", 1, "real", 1)).statusCode());
        assertEquals(403, enviar(eva, "ajustes", Map.of()).statusCode());
    }

    @Test
    void comparaPeriodosYGuardaLaEstrategia() throws Exception {
        var anio = Map.of("frecuencia", "ANUAL", "desde", "2021-01-01", "hasta", "2021-12-31");
        var antes = Map.of("frecuencia", "ANUAL", "desde", "2020-01-01", "hasta", "2020-12-31");
        assertTrue(enviar(ana, "tendencias", Map.of("vision", "1", "actual", anio, "anterior", antes)).body().contains("-6.56"));
        assertEquals(200, enviar(ana, "dafo", Map.of("vision", "1", "departamento", "", "celdas",
                List.of(Map.of("perspectiva", "1", "tipo", "FORTALEZA", "texto", "Marca")))).statusCode());
        assertTrue(pedir(ana, "dafo?vision=1").body().contains("Marca"));
        assertEquals(200, enviar(ana, "mapa", Map.of("vision", 1, "posiciones", List.of(Map.of("objetivo", 1, "x", 30, "y", 40)),
                "flechas", List.of(Map.of("origen", 2, "destino", 1)))).statusCode());
        assertTrue(pedir(ana, "mapa?vision=1").body().contains("\"x\":30"));
        assertEquals(200, pedir(ana, "historico?vision=1&nivel=KPI&frecuencia=ANUAL&hasta=2026-01-31").statusCode());
        assertEquals(200, enviar(ana, "colores", Map.of("colores", List.of(Map.of("desde", 0, "texto", "#000000", "fondo", "#ffffff")))).statusCode());
    }

    @Test
    void noSePuedeConfigurarDosVeces() throws Exception {
        assertEquals(400, enviar(navegador(), "configurar", Map.of("cuenta", "eva", "nombre", "Eva", "clave", CLAVE)).statusCode());
    }

    @Test
    void rechazaPeticionesDeOtrasWebs() throws Exception {
        var sinCabecera = HttpRequest.newBuilder(uri("salir")).POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        assertEquals(403, ana.send(sinCabecera, HttpResponse.BodyHandlers.ofString()).statusCode());
        var otroOrigen = HttpRequest.newBuilder(uri("salir")).header("X-Cuadro", "1").header("Origin", "http://otra.example")
                .POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        assertEquals(403, ana.send(otroOrigen, HttpResponse.BodyHandlers.ofString()).statusCode());
        try (Socket s = new Socket("127.0.0.1", servidor.puerto())) {
            s.getOutputStream().write("GET /api/estado HTTP/1.1\r\nHost: otra.example\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            assertTrue(new String(s.getInputStream().readAllBytes(), StandardCharsets.UTF_8).startsWith("HTTP/1.1 403"));
        }
    }

    @Test
    void laCookieNoSePuedeLeerDesdeJavaScript() throws Exception {
        String cookie = enviar(navegador(), "entrar", Map.of("cuenta", "ana", "clave", CLAVE)).headers().firstValue("Set-Cookie").orElseThrow();
        assertTrue(cookie.contains("HttpOnly") && cookie.contains("SameSite=Strict"), cookie);
    }

    @Test
    void laInterfazNoUsaTextosSinTraducir() throws Exception {
        var textos = Json.leerObjeto(cuadro.datos.Base.leerRecurso("/web/textos/es.json"));
        for (var ficha : cuadro.cuadromando.Ficha.values()) {
            assertTrue(textos.containsKey(ficha.name()), ficha.name());
            for (var campo : ficha.campos()) {
                assertTrue(textos.containsKey("campo_" + campo.nombre()), campo.nombre());
                for (String opcion : campo.opciones()) assertTrue(textos.containsKey(opcion), opcion);
            }
        }
        for (var ajuste : cuadro.cuadromando.Ajustes.Ajuste.values()) assertTrue(textos.containsKey(ajuste.name()), ajuste.name());
        for (var tipo : cuadro.cuadromando.Estrategia.Tipo.values()) assertTrue(textos.containsKey(tipo.name()), tipo.name());
        for (String archivo : new String[] {"acceso", "ajustes", "app", "cuadro", "estrategia", "estructura",
                "excel", "fichas", "filtro", "graficos", "informes", "medir", "paneles", "resultado", "usuarios"}) {
            var usos = java.util.regex.Pattern.compile("\\bt\\('([^']+)'[,)]").matcher(cuadro.datos.Base.leerRecurso("/web/" + archivo + ".js"));
            while (usos.find()) assertTrue(textos.containsKey(usos.group(1)), archivo + ": " + usos.group(1));
        }
    }

    @Test
    void entregaSoloLosArchivosDeLaWeb() throws Exception {
        assertEquals(200, estado("/"));
        assertEquals(200, estado("/app.js"));
        assertEquals(404, estado("/esquema/001.sql"));
        assertTrue(estado("/%2e%2e/esquema/001.sql") >= 400);
    }

    private int adjuntar(String datos, byte[] bytes) throws Exception {
        return ana.send(HttpRequest.newBuilder(uri("adjuntos?" + datos)).header("X-Cuadro", "1").header("Content-Type", "application/octet-stream")
                .POST(HttpRequest.BodyPublishers.ofByteArray(bytes)).build(), HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    private int estado(String ruta) throws Exception {
        var pet = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + servidor.puerto() + ruta)).build();
        return ana.send(pet, HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    private HttpResponse<String> pedir(HttpClient quien, String ruta) throws Exception {
        return quien.send(HttpRequest.newBuilder(uri(ruta)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> enviar(HttpClient quien, String ruta, Map<String, ?> datos) throws Exception {
        return quien.send(HttpRequest.newBuilder(uri(ruta)).header("X-Cuadro", "1")
                .POST(HttpRequest.BodyPublishers.ofString(Json.escribir(datos))).build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String ruta) {
        return URI.create("http://127.0.0.1:" + servidor.puerto() + "/api/" + ruta);
    }

    private static HttpClient navegador() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
    }
}
