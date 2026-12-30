package cuadro.codigo;

import cuadro.calculo.ErrorFormula;
import cuadro.programas.Interprete;
import cuadro.programas.Lenguaje;
import cuadro.util.Json;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Hace el código en otro proceso, {@link Hijo}. Así un bucle sin fin o un exceso de memoria no paran la aplicación.
 *
 * <p>Se hablan con una línea de JSON por petición y otra por respuesta.
 */
public final class ProcesoAparte implements Interprete {
    private static final String MEMORIA = "-Xmx512m";
    /** Para abrir el proceso y cargar un lenguaje, que en un equipo lento o la primera vez tarda. No cuenta en el límite del código. */
    private static final Duration PREPARACION = Duration.ofMinutes(1);
    private static final long ESPERA_TRAS_TARDAR = Duration.ofMinutes(1).toNanos();

    private final Path datos;
    private final Path lenguajes;
    private final Duration limite;
    private final ExecutorService lector = Executors.newVirtualThreadPerTaskExecutor();
    /** Textos que han tardado demasiado y cuándo. Durante un minuto no se repiten, para no esperar en cada medición. */
    private final Map<String, Long> lentos = new ConcurrentHashMap<>();
    /** Lenguajes que ya ha cargado el proceso actual. */
    private final Set<Object> preparados = new HashSet<>();
    private Process proceso;
    private Writer entrada;
    private BufferedReader salida;

    /**
     * @param datos archivo de la base de datos
     * @param lenguajes carpeta con archivos .jar de otros lenguajes, por ejemplo Renjin para R
     * @param limite lo máximo que puede tardar cada ejecución
     */
    public ProcesoAparte(Path datos, Path lenguajes, Duration limite) {
        this.datos = datos;
        this.lenguajes = lenguajes;
        this.limite = limite;
    }

    @Override
    public Resultado ejecutar(Lenguaje lenguaje, String texto, Map<String, ?> variables, Acceso acceso) {
        Map<String, Object> r = pedir(texto, Map.of("lenguaje", lenguaje, "texto", texto, "variables", variables, "acceso", acceso));
        @SuppressWarnings("unchecked")
        Map<String, Object> cambiadas = (Map<String, Object>) r.get("variables");
        return new Resultado(r.get("valor"), cambiadas, (String) r.get("salida"));
    }

    @Override
    public void comprobar(Lenguaje lenguaje, String texto) {
        pedir(texto, Map.of("lenguaje", lenguaje, "texto", texto));
    }

    @Override
    public synchronized void close() {
        terminar();
        lector.shutdownNow();
    }

    private synchronized Map<String, Object> pedir(String texto, Map<String, Object> peticion) {
        Long desde = lentos.get(texto);
        if (desde != null && System.nanoTime() - desde < ESPERA_TRAS_TARDAR) throw tarda();
        lentos.remove(texto);
        String linea;
        try {
            if (proceso == null || !proceso.isAlive()) arrancar();
            Object lenguaje = peticion.get("lenguaje");
            if (preparados.add(lenguaje)) enviar(Map.of("lenguaje", lenguaje), PREPARACION);
            linea = enviar(peticion, limite);
        } catch (TimeoutException e) {
            terminar();
            lentos.put(texto, System.nanoTime());
            throw tarda();
        } catch (InterruptedException e) {
            terminar();
            Thread.currentThread().interrupt();
            throw new ErrorFormula("El código se ha interrumpido");
        } catch (IOException | ExecutionException e) {
            linea = null;
        }
        if (linea == null) {
            terminar();
            throw new ErrorFormula("El código ha cerrado el proceso en el que se hacía");
        }
        Map<String, Object> respuesta = Json.leerObjeto(linea);
        if (respuesta.get("error") instanceof String error) throw new ErrorFormula(error);
        return respuesta;
    }

    private String enviar(Map<String, Object> peticion, Duration maximo) throws IOException, InterruptedException, ExecutionException, TimeoutException {
        entrada.write(Json.escribir(peticion) + "\n");
        entrada.flush();
        return lector.submit(salida::readLine).get(maximo.toMillis(), TimeUnit.MILLISECONDS);
    }

    private void arrancar() throws IOException {
        Path carpeta = Path.of(System.getProperty("java.home"), "bin");
        Path sinConsola = carpeta.resolve("javaw.exe"); // en Windows, para que no se abra una ventana negra
        String java = (Files.exists(sinConsola) ? sinConsola : carpeta.resolve("java")).toString();
        ProcessBuilder p = new ProcessBuilder(List.of(java, MEMORIA, "-Dfile.encoding=UTF-8", "--enable-native-access=ALL-UNNAMED",
                Hijo.class.getName(), datos.toAbsolutePath().toString()));
        p.environment().put("CLASSPATH", System.getProperty("java.class.path") + File.pathSeparator + lenguajes.toAbsolutePath() + File.separator + "*");
        p.redirectError(ProcessBuilder.Redirect.DISCARD);
        preparados.clear();
        proceso = p.start();
        entrada = proceso.outputWriter(StandardCharsets.UTF_8);
        salida = proceso.inputReader(StandardCharsets.UTF_8);
    }

    private void terminar() {
        if (proceso != null) proceso.destroyForcibly();
        proceso = null;
    }

    private ErrorFormula tarda() {
        return new ErrorFormula("El código tarda más de " + limite.toSeconds() + " segundos");
    }
}
