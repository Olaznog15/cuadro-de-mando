package cuadro.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    void elCodigoIncrustadoQuedaAislado() throws Exception {
        String codigo = "<script>document.title = 'hola'</script>";
        var panel = Map.of("tipo", "INCRUSTADO", "titulo", "", "consulta", "", "direccion", codigo, "entero", false);
        assertEquals(200, enviar(ana, "espacios", Map.of("nombre", "Noticias", "descripcion", "", "paneles", List.of(panel))).statusCode());
        var respuesta = pedir(ana, "espacios/incrustado?id=1&panel=0");
        assertTrue(respuesta.body().endsWith(codigo), respuesta.body());
        assertTrue(respuesta.headers().firstValue("Content-Security-Policy").orElseThrow().startsWith("sandbox allow-scripts allow-popups allow-forms;"));
        assertEquals(401, pedir(navegador(), "espacios/incrustado?id=1&panel=0").statusCode());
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
        assertEquals(200, adjuntar("ficha=1&nombre=plan%20a%C3%B1o.html", bytes));
        var lista = pedir(ana, "adjuntos").body();
        assertTrue(lista.contains("plan año.html"), lista);
        var respuesta = ana.send(HttpRequest.newBuilder(uri("adjunto?id=1")).build(), HttpResponse.BodyHandlers.ofByteArray());
        org.junit.jupiter.api.Assertions.assertArrayEquals(bytes, respuesta.body());
        assertTrue(respuesta.headers().firstValue("Content-Disposition").orElseThrow().startsWith("attachment"), "un HTML nunca se abre dentro de la aplicación");
        assertEquals("application/octet-stream", respuesta.headers().firstValue("Content-Type").orElseThrow());
        assertEquals(400, adjuntar("ficha=1&nombre=grande", new byte[20 * 1024 * 1024 + 1]));
        assertEquals(400, adjuntar("ficha=99&nombre=a", bytes));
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
                if (campo.clase() == cuadro.cuadromando.Campo.Clase.CODIGO && !campo.nombre().equals("texto")) assertTrue(textos.containsKey("etiqueta_" + ficha), ficha.name());
                for (String opcion : campo.opciones()) assertTrue(opcion.matches("\\d?") || textos.containsKey(opcion), opcion);
            }
        }
        for (var ajuste : cuadro.cuadromando.Ajustes.Ajuste.values()) assertTrue(textos.containsKey(ajuste.name()), ajuste.name());
        for (var tipo : cuadro.cuadromando.Estrategia.Tipo.values()) assertTrue(textos.containsKey(tipo.name()), tipo.name());
        for (Enum<?>[] grupo : new Enum<?>[][] {cuadro.avisos.Tareas.Tipo.values(), cuadro.avisos.Correo.Estado.values(), cuadro.procesos.Tramite.values(), cuadro.mejora.Proyectos.Fase.values()})
            for (var valor : grupo) assertTrue(textos.containsKey(valor.name()), valor.name());
        for (Enum<?>[] grupo : new Enum<?>[][] {cuadro.consultas.Consultas.Grafico.values(), cuadro.cuadromando.Espacios.Tipo.values()})
            for (var valor : grupo) assertTrue(textos.containsKey(valor.name()), valor.name());
        for (var valor : cuadro.avisos.Tareas.Avisar.values()) assertTrue(textos.containsKey("avisar_" + valor), valor.name());
        for (var valor : cuadro.avisos.Cartero.Seguridad.values()) assertTrue(textos.containsKey("seguridad_" + valor), valor.name());
        var acciones = java.util.regex.Pattern.compile("(?:anotar|cambiar)\\([^\"]*\"([A-Z_]+[A-Z])\"");
        try (var fuentes = java.nio.file.Files.list(Path.of("src/main/java/cuadro/web"))) {
            for (Path fuente : fuentes.toList()) {
                var usadas = acciones.matcher(java.nio.file.Files.readString(fuente));
                while (usadas.find()) assertTrue(textos.containsKey("hecho_" + usadas.group(1)), usadas.group(1));
            }
        }
        for (String archivo : new String[] {"acceso", "agenda", "ajustes", "app", "aprobacion", "automatico", "codigo", "conexiones", "consultas", "csv", "cuadro", "cubos", "disenos", "ejemplos", "espacios", "estrategia", "estructura",
                "evaluaciones", "excel", "fichas", "filtro", "firma", "graficoConsulta", "graficos", "informes", "medir", "mejora", "organigrama", "paneles", "pdca", "pronosticos", "resultado", "usuarios"}) {
            var usos = java.util.regex.Pattern.compile("\\b(?:t|accion)\\('([^']+)'[,)]").matcher(cuadro.datos.Base.leerRecurso("/web/" + archivo + ".js"));
            while (usos.find()) assertTrue(textos.containsKey(usos.group(1)), archivo + ": " + usos.group(1));
        }
    }

    @Test
    void todosLosIdiomasEstanCompletos() throws Exception {
        var espanol = Json.leerObjeto(cuadro.datos.Base.leerRecurso("/web/textos/es.json"));
        List<String> mensajes = mensajesDelPrograma();
        assertTrue(mensajes.size() > 100, "se leen del código: " + mensajes.size());
        for (String idioma : new String[] {"en", "de", "fr", "it", "pt", "pt-BR", "ru", "ar", "ja", "zh", "zh-TW"}) {
            var textos = Json.leerObjeto(cuadro.datos.Base.leerRecurso("/web/textos/" + idioma + ".json"));
            for (var texto : espanol.entrySet()) assertEquals(huecos(texto.getValue()), huecos(textos.get(texto.getKey())), idioma + ": " + texto.getKey());
            assertEquals(List.of(), mensajes.stream().filter(m -> !textos.containsKey(m)).toList(), "sin traducir en " + idioma);
            for (String mensaje : mensajes) assertEquals(huecos(mensaje), huecos(textos.get(mensaje)), idioma + ": " + mensaje);
        }
    }

    /** Los mensajes de error que hay en el código, con {0}, {1}... en las partes que cambian. */
    private static List<String> mensajesDelPrograma() throws Exception {
        var error = java.util.regex.Pattern.compile("(?:ErrorUso|ErrorFormula|[^.]\\berror)\\(\\s*(\".*?)\\);", java.util.regex.Pattern.DOTALL);
        var trozo = java.util.regex.Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"|([^\"]+)");
        List<String> mensajes = new java.util.ArrayList<>();
        for (String modulo : new String[] {"nucleo", "procesos", "correo", "archivos", "aplicacion"}) {
            try (var archivos = java.nio.file.Files.walk(Path.of("..", modulo, "src", "main", "java"))) {
                for (Path archivo : archivos.filter(a -> a.toString().endsWith(".java")).toList()) {
                    var m = error.matcher(java.nio.file.Files.readString(archivo));
                    while (m.find()) {
                        StringBuilder mensaje = new StringBuilder();
                        int hueco = 0;
                        var t = trozo.matcher(m.group(1));
                        while (t.find()) {
                            if (t.group(1) != null) mensaje.append(t.group(1));
                            else if (t.group(2).contains("+")) mensaje.append('{').append(hueco++).append('}');
                        }
                        mensajes.add(mensaje.toString());
                    }
                }
            }
        }
        return mensajes;
    }

    private static List<String> huecos(Object texto) {
        assertTrue(texto instanceof String, "falta la traducción");
        return java.util.regex.Pattern.compile("\\{\\d}").matcher((String) texto).results().map(java.util.regex.MatchResult::group).sorted().toList();
    }

    @Test
    void seConfiguraEnOtroIdioma() throws Exception {
        try (Servidor otro = new Servidor(carpeta.resolve("otro"), 0, Clock.systemUTC())) {
            HttpClient eva = navegador();
            URI api = URI.create("http://127.0.0.1:" + otro.puerto() + "/api/");
            eva.send(HttpRequest.newBuilder(api.resolve("configurar")).header("X-Cuadro", "1").POST(HttpRequest.BodyPublishers.ofString(Json.escribir(
                    Map.of("cuenta", "eva", "nombre", "Eva", "clave", CLAVE, "ejemplo", true, "idioma", "de")))).build(), HttpResponse.BodyHandlers.ofString());
            assertTrue(eva.send(HttpRequest.newBuilder(api.resolve("opciones")).build(), HttpResponse.BodyHandlers.ofString()).body().contains("Vertrieb"));
        }
    }

    @Test
    void unProyectoSeApruebaPorPasos() throws Exception {
        enviar(ana, "fichas", Map.of("tipo", "EMPLEADO", "valores", Map.of("nombre", "Eva Ruiz", "departamento", List.of(2), "superior", List.of())));
        var tarea = Map.of("fase", "HACER", "nombre", "Visitar clientes", "descripcion", "", "inicio", "2026-01-01", "fin", "2026-02-01", "empleados", List.of("1"));
        var creado = enviar(ana, "pdca", Map.ofEntries(Map.entry("nombre", "Vender más"), Map.entry("descripcion", ""), Map.entry("inicio", "2026-01-01"), Map.entry("fin", "2026-12-31"),
                Map.entry("departamentos", List.of(2)), Map.entry("empleados", List.of(1)), Map.entry("kpis", List.of(1)), Map.entry("tareas", List.of(tarea)),
                Map.entry("mediciones", Map.of("frecuencia", "ANUAL", "desde", "2021-01-01", "hasta", "2021-12-31", "departamento", "", "empleado", ""))));
        assertEquals("{\"id\":1}", creado.body());
        assertEquals(200, enviar(ana, "aprobaciones/solicitar", Map.of("tramite", "PDCA", "elemento", 1)).statusCode());
        for (String paso : List.of("Plan", "Do", "Check", "Action")) {
            assertTrue(pedir(ana, "aprobaciones").body().contains("\"paso\":\"" + paso + "\""), paso);
            var detalle = Json.leerObjeto(pedir(ana, "pdca/uno?id=1").body());
            var pendiente = (Map<?, ?>) ((List<?>) detalle.get("pendientes")).getFirst();
            assertEquals(200, enviar(ana, "aprobaciones", Map.of("tramite", "PDCA", "elemento", 1, "paso", pendiente.get("id"), "aprobado", true, "seguir", true)).statusCode());
        }
        String lista = pedir(ana, "pdca").body();
        assertTrue(lista.contains("APROBADO") && lista.contains("Vender más (continuación)"), lista);
        assertTrue(pedir(ana, "pdca/uno?id=1").body().contains("\"nombre\":\"Ventas\""), "incluye el resultado del KPI");
    }

    @Test
    void laClaveDelCorreoNoSale() throws Exception {
        assertEquals(200, enviar(ana, "correo", Map.of("activo", false, "servidor", "smtp.example.org", "puerto", "587", "seguridad", "STARTTLS",
                "usuario", "ana", "clave", "secreto-del-correo", "remitente", "ana@example.org")).statusCode());
        enviar(ana, "fichas", Map.of("tipo", "SERVIDOR_ARCHIVOS", "valores", Map.of("nombre", "Central", "tipo", "SFTP", "servidor", "archivos.example.org", "clave", "secreto-del-ftp")));
        assertTrue(!pedir(ana, "fichas?tipo=SERVIDOR_ARCHIVOS").body().contains("secreto-del-ftp"));
        String correo = pedir(ana, "correo").body();
        assertTrue(correo.contains("\"conClave\":true") && !correo.contains("secreto-del-correo"), correo);
        assertEquals(400, enviar(ana, "tareas", Map.of("nombre", "x", "tipo", "HISTORICO", "activa", true, "hora", 25, "avisar", "NUNCA", "frecuencia", "ANUAL")).statusCode());
        assertEquals(200, enviar(ana, "tareas/hacer", Map.of("id", 1)).statusCode());
        assertEquals(200, enviar(ana, "notas", Map.of("fecha", "2026-05-01", "desde", "09:00", "hasta", "10:00", "titulo", "Reunión")).statusCode());
        assertTrue(pedir(ana, "notas?mes=2026-05-01").body().contains("Reunión"));
    }

    @Test
    void otrosProgramasEntranConSuLlave() throws Exception {
        String clave = (String) Json.leerObjeto(enviar(ana, "llaves", Map.of("nombre", "Almacén", "usuario", 1)).body()).get("clave");
        assertFalse(pedir(ana, "llaves").body().contains(clave));
        assertEquals(200, conLlave("api/" + INFORME, "Bearer " + clave, null).statusCode());
        assertEquals(401, conLlave("api/" + INFORME, "Bearer otra", null).statusCode());
        String medicion = Json.escribir(Map.of("kpi", 1, "frecuencia", "MES", "fecha", "2026-03-15", "objetivo", 100, "real", 72));
        assertEquals(200, conLlave("api/mediciones", "Bearer " + clave, medicion).statusCode());
        assertEquals(403, conLlave("api/llaves", "Bearer " + clave, "{}").statusCode(), "una llave no puede crear otras");
        String basica = "Basic " + java.util.Base64.getEncoder().encodeToString(("programa:" + clave).getBytes(StandardCharsets.UTF_8));
        String pide = "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Header/><s:Body>%s</s:Body></s:Envelope>";
        var informe = conLlave("soap", basica, pide.formatted("<informe xmlns=\"urn:cuadro-de-mando\"><vision>1</vision><frecuencia>ANUAL</frecuencia><desde>2014-01-01</desde><hasta>2021-12-31</hasta></informe>"));
        assertTrue(informe.statusCode() == 200 && informe.body().contains("<valor>73.02"), informe.body());
        assertEquals(200, conLlave("soap", basica, pide.formatted("<hacerTarea><id>1</id></hacerTarea>")).statusCode());
        var mal = conLlave("soap", basica, pide.formatted("<informe/>"));
        assertTrue(mal.statusCode() == 500 && mal.body().contains("<faultstring>"), mal.body());
        assertEquals(401, conLlave("soap", "Basic eA==", pide.formatted("<opciones/>")).statusCode());
        assertTrue(conLlave("soap", basica, "<!DOCTYPE a [<!ENTITY b SYSTEM \"file:///etc/hostname\">]><a>&b;</a>").body().contains("no es XML"));
        assertTrue(conLlave("soap?wsdl", basica, null).body().contains("operation name=\"medir\""));
        assertTrue(pedir(ana, "registro?buscar=almac").body().contains("CREAR_LLAVE"));
    }

    private HttpResponse<String> conLlave(String ruta, String autorizacion, String cuerpo) throws Exception {
        var pet = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + servidor.puerto() + "/" + ruta)).header("Authorization", autorizacion);
        if (cuerpo != null) pet.POST(HttpRequest.BodyPublishers.ofString(cuerpo));
        return navegador().send(pet.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void unaCopiaSeRecuperaAlVolverAAbrir() throws Exception {
        pedir(ana, "procesos"); // pone en marcha la otra base
        assertEquals(200, enviar(ana, "copias/hacer", Map.of()).statusCode());
        var copia = (Map<?, ?>) ((List<?>) Json.leerObjeto(pedir(ana, "copias").body()).get("copias")).getFirst();
        var bajada = ana.send(HttpRequest.newBuilder(uri("copias/bajar?nombre=" + copia.get("nombre"))).build(), HttpResponse.BodyHandlers.ofByteArray()).body();
        enviar(ana, "fichas", Map.of("tipo", "VISION", "valores", Map.of("nombre", "Posterior a la copia")));
        assertEquals(400, subirCopia(new byte[] {1, 2, 3}));
        assertEquals(400, pedir(ana, "copias/bajar?nombre=../cuadro.db").statusCode());
        assertEquals(200, subirCopia(bajada));
        assertTrue(pedir(ana, "copias").body().contains("\"preparada\":true"));
        servidor.close();
        servidor = new Servidor(carpeta, 0, Clock.systemUTC());
        assertEquals(200, enviar(ana, "entrar", Map.of("cuenta", "ana", "clave", CLAVE)).statusCode());
        String visiones = pedir(ana, "fichas?tipo=VISION").body();
        assertTrue(visiones.contains("VIS-1") && !visiones.contains("Posterior"), visiones);
        assertTrue(pedir(ana, "copias").body().contains("\"preparada\":false"));
        assertEquals(200, pedir(ana, "procesos").statusCode());
        try (var antes = java.nio.file.Files.list(carpeta.resolve("copias"))) {
            assertTrue(antes.anyMatch(a -> a.getFileName().toString().startsWith("antes-de-recuperar")), "lo que había se conserva");
        }
    }

    private int subirCopia(byte[] bytes) throws Exception {
        return ana.send(HttpRequest.newBuilder(uri("copias/subir")).header("X-Cuadro", "1").header("Content-Type", "application/octet-stream")
                .POST(HttpRequest.BodyPublishers.ofByteArray(bytes)).build(), HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    @Test
    void losDisenosSoloLosCambiaQuienAdministra() throws Exception {
        var pagina = "<p>${accion} ${datos.nombre} ${usuario}</p>";
        assertEquals("{\"id\":1}", enviar(ana, "fichas", Map.of("tipo", "FORMULARIO", "valores",
                Map.of("nombre", "Saludo", "pagina", pagina, "lenguaje", "GROOVY", "texto", "datos.nombre = datos.nombre?.toUpperCase(); 'Hola'", "para_todos", true))).body());
        assertEquals(200, enviar(ana, "fichas", Map.of("tipo", "FORMULARIO", "valores",
                Map.of("nombre", "Oculto", "pagina", pagina, "lenguaje", "GROOVY", "texto", "1", "para_todos", false))).statusCode());
        var mal = enviar(ana, "fichas", Map.of("tipo", "FORMULARIO", "valores", Map.of("nombre", "Mal", "pagina", "<#if", "lenguaje", "GROOVY", "texto", "1")));
        assertTrue(mal.statusCode() == 400 && mal.body().contains("pagina"), mal.body());
        assertEquals(200, enviar(ana, "usuarios", Map.of("cuenta", "eva", "nombre", "Eva", "clave", CLAVE, "roles", List.of(2), "departamentos", List.of(), "empleados", List.of())).statusCode());
        HttpClient eva = navegador();
        enviar(eva, "entrar", Map.of("cuenta", "eva", "clave", CLAVE));
        String lista = pedir(eva, "disenos?tipo=FORMULARIO").body();
        assertTrue(lista.contains("Saludo") && !lista.contains("Oculto"), lista);
        var hecho = Json.leerObjeto(enviar(eva, "formularios/hacer", Map.of("id", 1, "accion", "enviar", "datos", Map.of("nombre", "<b>"))).body());
        assertEquals(Map.of("html", "<p>enviar &lt;B&gt; eva</p>", "mensaje", "Hola"), hecho);
        assertEquals(400, enviar(eva, "formularios/hacer", Map.of("id", 2, "accion", "", "datos", Map.of())).statusCode());
        assertEquals(400, pedir(eva, "disenos?tipo=KPI").statusCode());
        assertEquals(400, pedir(eva, "adjuntos?tipo=PLANTILLA").statusCode());
        assertTrue(enviar(eva, "fichas", Map.of("tipo", "FORMULARIO", "valores", Map.of())).statusCode() >= 400);
        assertTrue(!pedir(eva, "fichas?tipo=PLANTILLA").body().contains("filas"));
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
