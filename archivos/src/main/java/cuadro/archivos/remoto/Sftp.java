package cuadro.archivos.remoto;

import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.HostKey;
import com.jcraft.jsch.HostKeyRepository;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.SftpException;
import com.jcraft.jsch.UserInfo;
import cuadro.archivos.Conector.Conexion;
import cuadro.archivos.Conector.Servidor;
import cuadro.util.ErrorUso;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.List;

/** SFTP. Comprueba la huella del servidor antes de enviarle la contraseña. */
final class Sftp implements Conexion {
    private final Huella huella;
    private final Session sesion;
    private final ChannelSftp canal;

    Sftp(Servidor s, String carpeta) throws JSchException, SftpException {
        huella = new Huella(s.huella());
        JSch jsch = new JSch();
        jsch.setHostKeyRepository(huella);
        sesion = jsch.getSession(s.usuario(), s.servidor(), s.puerto());
        sesion.setPassword(s.clave().getBytes(StandardCharsets.UTF_8));
        sesion.setConfig("StrictHostKeyChecking", "yes");
        sesion.setConfig("PreferredAuthentications", "password,keyboard-interactive");
        sesion.setTimeout(ConectorRemoto.LIMITE_MS);
        try {
            sesion.connect(ConectorRemoto.LIMITE_MS);
            canal = (ChannelSftp) sesion.openChannel("sftp");
            canal.connect(ConectorRemoto.LIMITE_MS);
            if (!carpeta.isEmpty()) canal.cd(carpeta);
        } catch (JSchException | SftpException e) {
            close();
            if (huella.cambiada) throw new ErrorUso("La huella del servidor ha cambiado. Si es normal, bórrala en sus datos para aceptar la nueva: " + huella.vista);
            throw e;
        }
    }

    @Override
    public List<String> nombres() throws SftpException {
        return canal.ls(".").stream().filter(a -> a.getAttrs().isReg()).map(ChannelSftp.LsEntry::getFilename).sorted().toList();
    }

    @Override
    public void bajar(String nombre, Path destino) throws SftpException, IOException {
        try (OutputStream salida = Files.newOutputStream(destino)) {
            canal.get(literal(nombre), salida);
        }
    }

    @Override
    public void subir(Path origen, String nombre) throws SftpException, IOException {
        try (InputStream entrada = Files.newInputStream(origen)) {
            canal.put(entrada, literal(nombre));
        }
    }

    @Override
    public String huella() {
        return huella.vista;
    }

    @Override
    public void close() {
        sesion.disconnect();
    }

    /** La biblioteca interpreta estos signos en los nombres. */
    private static String literal(String nombre) {
        return nombre.replaceAll("[*?\\\\]", "\\\\$0");
    }

    /** Compara la clave que presenta el servidor con la huella guardada, o la acepta si es la primera vez. */
    private static final class Huella implements HostKeyRepository {
        private final String esperada;
        private String vista = "";
        private boolean cambiada;

        Huella(String esperada) {
            this.esperada = esperada;
        }

        @Override
        public int check(String servidor, byte[] clave) {
            try {
                vista = "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(clave));
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
            cambiada = !esperada.isEmpty() && !esperada.equals(vista);
            return cambiada ? CHANGED : OK;
        }

        @Override
        public void add(HostKey clave, UserInfo quien) {}

        @Override
        public void remove(String servidor, String tipo) {}

        @Override
        public void remove(String servidor, String tipo, byte[] clave) {}

        @Override
        public String getKnownHostsRepositoryID() {
            return "huella";
        }

        @Override
        public HostKey[] getHostKey() {
            return new HostKey[0];
        }

        @Override
        public HostKey[] getHostKey(String servidor, String tipo) {
            return new HostKey[0];
        }
    }
}
