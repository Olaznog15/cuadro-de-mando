package cuadro.consultas;

import cuadro.util.ErrorUso;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.List;
import java.util.Properties;
import java.util.ServiceLoader;
import org.sqlite.SQLiteConfig;

/** Se conecta a otras bases de datos con los controladores JDBC que haya en una carpeta. Para añadir uno basta con copiar su archivo. */
public final class Controladores {
    private static final SQLiteConfig SOLO_LECTURA = new SQLiteConfig();

    static {
        SOLO_LECTURA.setReadOnly(true);
    }

    private final Path carpeta;
    private List<Path> cargados = List.of();
    private ClassLoader cargador = Controladores.class.getClassLoader();

    public Controladores(Path carpeta) {
        this.carpeta = carpeta;
    }

    /** Abre una conexión que solo puede leer, si el controlador lo permite. */
    public Connection abrir(String url, String usuario, String clave) throws SQLException {
        boolean sqlite = url.startsWith("jdbc:sqlite:"); // solo se puede limitar a lectura al abrirla
        Properties datos = sqlite ? SOLO_LECTURA.toProperties() : new Properties();
        if (!usuario.isEmpty()) datos.put("user", usuario);
        if (!clave.isEmpty()) datos.put("password", clave);
        for (Driver d : ServiceLoader.load(Driver.class, cargador())) {
            if (!d.acceptsURL(url)) continue;
            Connection c = d.connect(url, datos);
            if (c == null) continue;
            if (!sqlite) c.setReadOnly(true);
            return c;
        }
        throw new ErrorUso("Falta el controlador para esa base de datos. Copia su archivo .jar en " + carpeta);
    }

    private synchronized ClassLoader cargador() {
        try {
            Files.createDirectories(carpeta);
            List<Path> archivos;
            try (var lista = Files.list(carpeta)) {
                archivos = lista.filter(a -> a.toString().endsWith(".jar")).sorted().toList();
            }
            if (!archivos.equals(cargados)) {
                URL[] urls = new URL[archivos.size()];
                for (int i = 0; i < urls.length; i++) urls[i] = archivos.get(i).toUri().toURL();
                cargador = new URLClassLoader(urls, Controladores.class.getClassLoader());
                cargados = archivos;
            }
            return cargador;
        } catch (IOException e) {
            throw new ErrorUso("No se puede leer la carpeta " + carpeta);
        }
    }
}
