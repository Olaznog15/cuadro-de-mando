package cuadro.archivos.remoto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.archivos.Transferencias;
import cuadro.cuadromando.Ficha;
import cuadro.cuadromando.Fichas;
import cuadro.datos.Base;
import cuadro.programas.Interprete;
import cuadro.programas.Lenguaje;
import cuadro.programas.Programas;
import cuadro.util.ErrorUso;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.ftpserver.FtpServer;
import org.apache.ftpserver.FtpServerFactory;
import org.apache.ftpserver.listener.ListenerFactory;
import org.apache.ftpserver.usermanager.impl.BaseUser;
import org.apache.ftpserver.usermanager.impl.WritePermission;
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Con servidores FTP y SFTP de verdad. */
class TransferenciasTest {
    private static final Charset LATINO = Charset.forName("ISO-8859-1");
    @TempDir Path carpeta;
    private Path remota;
    private Path local;
    private Base base;
    private Fichas fichas;
    private Transferencias transferencias;
    private Map<String, ?> recibidas;

    /** En lugar de ejecutar el código, guarda lo que recibe y devuelve su texto. */
    private final Interprete interprete = new Interprete() {
        @Override
        public Resultado ejecutar(Lenguaje lenguaje, String texto, Map<String, ?> variables, Acceso acceso) {
            recibidas = variables;
            return new Resultado(texto, Map.of(), "leído");
        }

        @Override
        public void comprobar(Lenguaje lenguaje, String texto) {}

        @Override
        public void close() {}
    };

    @BeforeEach
    void abrir() throws Exception {
        remota = Files.createDirectories(carpeta.resolve("remota/ventas")).getParent();
        local = carpeta.resolve("local");
        base = new Base(carpeta.resolve("prueba.db"));
        fichas = new Fichas(base, new Programas(base, interprete));
        transferencias = new Transferencias(base, new ConectorRemoto(), interprete, local, Clock.fixed(Instant.parse("2026-05-02T10:00:00Z"), ZoneOffset.UTC));
        Files.write(remota.resolve("ventas/v20260501.txt"), "cabecera\r\nA01Añil   12\r\n\r\nB02Rojo    7\r\n".getBytes(LATINO));
        Files.writeString(remota.resolve("ventas/otro.csv"), "x");
    }

    @AfterEach
    void cerrar() {
        base.close();
    }

    @Test
    void traeDeUnSftpYSeparaCadaLinea() throws Exception {
        try (SshServer servidor = sftp("clave.ser")) {
            long id = servidor("SFTP", servidor.getPort());
            assertEquals(List.of(), transferencias.probar(id));
            String huella = (String) fichas.listar(Ficha.SERVIDOR_ARCHIVOS).getFirst().get("huella");
            assertTrue(huella.startsWith("SHA256:"), huella);
            var t = transferencia(id, "BAJAR", "v{fecha-1}.txt\n*.csv");
            t.putAll(Map.of("programa", programa(""), "leer", true, "codificacion", "ISO-8859-1", "saltar", BigDecimal.ONE, "corte", "POSICIONES", "partes", "codigo;1;3\nnombre;4;9\ncantidad;10;12"));
            assertEquals("v20260501.txt\notro.csv\nleído", transferencias.hacer(fichas.guardar(Ficha.TRANSFERENCIA, null, "", t)));
            assertEquals("x", Files.readString(local.resolve("otro.csv")));
            var primero = (Map<?, ?>) ((List<?>) recibidas.get("archivos")).getFirst();
            assertEquals(List.of(Map.of("codigo", "A01", "nombre", "Añil  ", "cantidad", " 12"), Map.of("codigo", "B02", "nombre", "Rojo  ", "cantidad", "  7")), primero.get("filas"));
            servidor.stop();
        }
        try (SshServer impostor = sftp("otra.ser")) {
            base.ejecutar("UPDATE servidor_archivos SET puerto = ?", impostor.getPort());
            assertTrue(assertThrows(ErrorUso.class, () -> transferencias.probar(1)).getMessage().contains("huella"));
        }
    }

    @Test
    void llevaYTraePorFtp() throws Exception {
        FtpServer servidor = ftp();
        try {
            Files.createDirectories(local);
            Files.writeString(local.resolve("informe.txt"), "hola");
            Files.writeString(local.resolve("no.txt"), "no");
            long id = servidor("FTP", puertoFtp);
            var t = transferencia(id, "SUBIR", "inf*");
            t.put("programa_nombres", programa(local.resolve("no.txt").toString()));
            assertEquals("informe.txt\nno.txt\n", transferencias.hacer(fichas.guardar(Ficha.TRANSFERENCIA, null, "", t)));
            assertEquals("hola", Files.readString(remota.resolve("ventas/informe.txt")));
            assertEquals("v20260501.txt\n", transferencias.hacer(fichas.guardar(Ficha.TRANSFERENCIA, null, "", transferencia(id, "BAJAR", "v????????.txt"))));
            assertTrue(assertThrows(ErrorUso.class, () -> transferencias.hacer(fichas.guardar(Ficha.TRANSFERENCIA, null, "", transferencia(id, "BAJAR", "falta.txt")))).getMessage().contains("550"));
            assertFalse(Files.exists(local.resolve("falta.txt")));
            assertThrows(ErrorUso.class, () -> transferencias.hacer(fichas.guardar(Ficha.TRANSFERENCIA, null, "", transferencia(id, "BAJAR", "../ventas/otro.csv"))));
        } finally {
            servidor.stop();
        }
        assertThrows(ErrorUso.class, () -> transferencias.probar(1));
    }

    @Test
    void laClaveSeConservaSiSeDejaVacia() {
        long id = servidor("SFTP", 22);
        fichas.guardar(Ficha.SERVIDOR_ARCHIVOS, id, "", Map.of("nombre", "Otro nombre", "tipo", "SFTP", "servidor", "127.0.0.1", "clave", ""));
        assertEquals("", fichas.listar(Ficha.SERVIDOR_ARCHIVOS).getFirst().get("clave"));
        assertEquals("secreta", base.consultar("SELECT clave FROM servidor_archivos", r -> r.getString(1)).getFirst());
    }

    @Test
    void avisaDeLoQueEstaMalEscrito() {
        long id = servidor("SFTP", 22);
        for (Map<String, Object> mal : List.<Map<String, Object>>of(Map.of("nombres", ""), Map.of("nombres", "{fecha:bbb}"), Map.of("codificacion", "nada"), Map.of("carpeta_local", "relativa"),
                Map.of("corte", "POSICIONES", "partes", "a;5;1"), Map.of("corte", "SEPARADOR", "partes", "a;1"), Map.of("corte", "BYTES"))) {
            var t = transferencia(id, "BAJAR", "a.txt");
            t.putAll(mal);
            assertThrows(ErrorUso.class, () -> fichas.guardar(Ficha.TRANSFERENCIA, null, "", t), mal.toString());
        }
        assertThrows(ErrorUso.class, () -> fichas.sinCodigo().listar(Ficha.SERVIDOR_ARCHIVOS));
    }

    private long servidor(String tipo, int puerto) {
        return fichas.guardar(Ficha.SERVIDOR_ARCHIVOS, null, "", Map.of("nombre", "Central", "tipo", tipo, "servidor", "127.0.0.1", "puerto", BigDecimal.valueOf(puerto), "usuario", "ana", "clave", "secreta"));
    }

    private long programa(String texto) {
        return fichas.guardar(Ficha.PROGRAMA, null, "", Map.of("nombre", "Programa", "lenguaje", "GROOVY", "texto", texto.isEmpty() ? " " : texto));
    }

    private static Map<String, Object> transferencia(long servidor, String sentido, String nombres) {
        return new HashMap<>(Map.of("nombre", "Ventas", "servidor_archivos", servidor, "sentido", sentido, "carpeta", "ventas", "nombres", nombres));
    }

    private SshServer sftp(String clave) throws Exception {
        SshServer s = SshServer.setUpDefaultServer();
        s.setHost("127.0.0.1");
        s.setKeyPairProvider(new SimpleGeneratorHostKeyProvider(carpeta.resolve(clave)));
        s.setPasswordAuthenticator((usuario, c, _) -> usuario.equals("ana") && c.equals("secreta"));
        s.setSubsystemFactories(List.of(new SftpSubsystemFactory()));
        s.setFileSystemFactory(new VirtualFileSystemFactory(remota));
        s.start();
        return s;
    }

    private int puertoFtp;

    private FtpServer ftp() throws Exception {
        FtpServerFactory fabrica = new FtpServerFactory();
        ListenerFactory escucha = new ListenerFactory();
        escucha.setServerAddress("127.0.0.1");
        escucha.setPort(0);
        fabrica.addListener("default", escucha.createListener());
        BaseUser ana = new BaseUser();
        ana.setName("ana");
        ana.setPassword("secreta");
        ana.setHomeDirectory(remota.toString());
        ana.setAuthorities(List.of(new WritePermission()));
        fabrica.getUserManager().save(ana);
        FtpServer s = fabrica.createServer();
        s.start();
        puertoFtp = fabrica.getListener("default").getPort();
        return s;
    }
}
