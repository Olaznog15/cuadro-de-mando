package cuadro.web;

import java.nio.file.Path;
import java.time.Clock;

/** Arranca la aplicación en este equipo. */
public final class Principal {
    private static final int PUERTO = 8321;

    private Principal() {}

    /** Variables de entorno opcionales: CUADRO_DATOS (carpeta) y CUADRO_PUERTO. */
    public static void main(String[] args) throws Exception {
        String carpeta = System.getenv("CUADRO_DATOS");
        String puerto = System.getenv("CUADRO_PUERTO");
        Path datos = carpeta == null ? Path.of(System.getProperty("user.home"), "CuadroDeMando") : Path.of(carpeta);
        Servidor servidor = new Servidor(datos, puerto == null ? PUERTO : Integer.parseInt(puerto), Clock.systemUTC());
        Runtime.getRuntime().addShutdownHook(new Thread(servidor::close));
        System.out.println("Cuadro de mando listo en http://localhost:" + servidor.puerto());
        System.out.println("Datos en " + datos.toAbsolutePath());
        servidor.esperar();
    }
}
