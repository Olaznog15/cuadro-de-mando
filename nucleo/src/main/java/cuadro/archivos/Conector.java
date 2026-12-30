package cuadro.archivos;

import java.nio.file.Path;
import java.util.List;

/** Habla con servidores de archivos. El núcleo no depende de ninguna biblioteca para ello. */
@FunctionalInterface
public interface Conector {
    enum Tipo {
        SFTP(22), FTPS(21), FTP(21);

        public final int puerto;

        Tipo(int puerto) {
            this.puerto = puerto;
        }
    }

    /** @param huella la que tiene que presentar un servidor SFTP, o vacía para aceptar la que tenga */
    record Servidor(Tipo tipo, String servidor, int puerto, String usuario, String clave, String huella) {}

    /** Conexión con una carpeta del servidor. */
    interface Conexion extends AutoCloseable {
        /** Los archivos que hay en la carpeta, sin las subcarpetas. */
        List<String> nombres() throws Exception;

        void bajar(String nombre, Path destino) throws Exception;

        void subir(Path origen, String nombre) throws Exception;

        /** Lo que identifica al servidor, o vacío si no lo hay. */
        String huella();

        @Override
        void close();
    }

    /** @param carpeta vacía para la inicial */
    Conexion abrir(Servidor servidor, String carpeta) throws Exception;
}
