package cuadro.web;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;

/** Arranca la aplicación en este equipo. */
public final class Principal {
    private static final int PUERTO = 8321;
    /** La ponen los instaladores: abre el navegador y enseña una ventana para cerrarla. */
    private static final String ESCRITORIO = "cuadro.escritorio";

    private Principal() {}

    /** Variables de entorno opcionales: CUADRO_DATOS (carpeta) y CUADRO_PUERTO. */
    public static void main(String[] args) throws Exception {
        String carpeta = System.getenv("CUADRO_DATOS");
        String puerto = System.getenv("CUADRO_PUERTO");
        Path datos = carpeta == null ? Path.of(System.getProperty("user.home"), "CuadroDeMando") : Path.of(carpeta);
        int elegido = puerto == null ? PUERTO : Integer.parseInt(puerto);
        URI direccion = URI.create("http://localhost:" + elegido);
        boolean escritorio = Boolean.getBoolean(ESCRITORIO) && Ventana.hayPantalla();
        if (escritorio && yaAbierta(elegido)) {
            Ventana.navegar(direccion);
            return;
        }
        Servidor servidor;
        try {
            servidor = new Servidor(datos, elegido, Clock.systemUTC());
        } catch (Exception e) {
            if (escritorio) Ventana.fallo(e);
            throw e;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(servidor::close));
        System.out.println("Cuadro de mando listo en " + direccion);
        System.out.println("Datos en " + datos.toAbsolutePath());
        if (escritorio) {
            Ventana.abrir(direccion, () -> System.exit(0));
            Ventana.navegar(direccion);
        }
        servidor.esperar();
    }

    /** Si quien contesta en ese puerto es esta misma aplicación. */
    private static boolean yaAbierta(int puerto) throws InterruptedException {
        try (HttpClient cliente = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()) {
            var pet = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + "/api/estado")).timeout(Duration.ofSeconds(3)).build();
            return cliente.send(pet, HttpResponse.BodyHandlers.ofString()).body().contains("\"configurado\"");
        } catch (IOException e) {
            return false;
        }
    }
}
