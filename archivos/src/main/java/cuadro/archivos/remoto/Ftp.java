package cuadro.archivos.remoto;

import cuadro.archivos.Conector.Conexion;
import cuadro.archivos.Conector.Servidor;
import cuadro.archivos.Conector.Tipo;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import org.apache.commons.net.ftp.FTP;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPFile;
import org.apache.commons.net.ftp.FTPSClient;

/** FTP y FTPS. */
final class Ftp implements Conexion {
    private final FTPClient cliente;

    Ftp(Servidor s, String carpeta) throws IOException {
        cliente = s.tipo() == Tipo.FTPS ? seguro() : new FTPClient();
        cliente.setControlEncoding(StandardCharsets.UTF_8.name());
        cliente.setConnectTimeout(ConectorRemoto.LIMITE_MS);
        cliente.setDefaultTimeout(ConectorRemoto.LIMITE_MS);
        cliente.setDataTimeout(Duration.ofMillis(ConectorRemoto.LIMITE_MS));
        try {
            cliente.connect(s.servidor(), s.puerto());
            // Sin usuario se entra como invitado, que es lo habitual en los FTP públicos.
            comprobar(cliente.login(s.usuario().isEmpty() ? "anonymous" : s.usuario(), s.clave()));
            cliente.enterLocalPassiveMode();
            comprobar(cliente.setFileType(FTP.BINARY_FILE_TYPE));
            if (cliente instanceof FTPSClient f) { // también cifra los archivos, no solo la contraseña
                f.execPBSZ(0);
                f.execPROT("P");
            }
            if (!carpeta.isEmpty()) comprobar(cliente.changeWorkingDirectory(carpeta));
        } catch (IOException | RuntimeException e) {
            close();
            throw e;
        }
    }

    /** Solo acepta certificados válidos para el nombre del servidor; de fábrica, la biblioteca acepta cualquiera. */
    private static FTPSClient seguro() {
        FTPSClient f = new FTPSClient(false);
        f.setTrustManager(null);
        f.setEndpointCheckingEnabled(true);
        return f;
    }

    @Override
    public List<String> nombres() throws IOException {
        FTPFile[] archivos = cliente.listFiles();
        comprobar(org.apache.commons.net.ftp.FTPReply.isPositiveCompletion(cliente.getReplyCode()));
        return Stream.of(archivos).filter(FTPFile::isFile).map(FTPFile::getName).sorted().toList();
    }

    @Override
    public void bajar(String nombre, Path destino) throws IOException {
        try (OutputStream salida = Files.newOutputStream(destino)) {
            comprobar(cliente.retrieveFile(nombre, salida));
        }
    }

    @Override
    public void subir(Path origen, String nombre) throws IOException {
        try (InputStream entrada = Files.newInputStream(origen)) {
            comprobar(cliente.storeFile(nombre, entrada));
        }
    }

    @Override
    public String huella() {
        return "";
    }

    @Override
    public void close() {
        try {
            if (cliente.isConnected()) cliente.disconnect();
        } catch (IOException e) {
            // Ya estaba cortada.
        }
    }

    private void comprobar(boolean bien) throws IOException {
        if (!bien) throw new IOException(cliente.getReplyString().strip());
    }
}
