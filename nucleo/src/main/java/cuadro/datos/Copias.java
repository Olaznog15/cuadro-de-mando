package cuadro.datos;

import cuadro.util.ErrorUso;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Copias de seguridad de todos los datos, hechas sin parar la aplicación.
 *
 * <p>Recuperar una necesita las bases cerradas, así que se deja preparada y se hace al abrir la aplicación la vez siguiente.
 */
public final class Copias {
    /** @param instante en segundos */
    public record Copia(String nombre, long instante, long bytes) {}

    private static final String BASE = "cuadro.db";
    /** Una copia de la base de Flowable, que ya es un zip. */
    private static final String PROCESOS = "procesos.zip";
    private static final String ARCHIVO_PROCESOS = "procesos.mv.db";
    private static final String PENDIENTE = "recuperar.zip";
    private static final String NOMBRE = "cuadro-\\d{8}-\\d{6}\\.zip";
    private static final DateTimeFormatter MARCA = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final int CONSERVAR = 14;

    private final Base base;
    private final Consumer<Path> copiarProcesos;
    private final Path datos;
    private final Supplier<String> elegida;
    private final Clock reloj;

    /**
     * @param copiarProcesos deja en ese archivo la copia de la base de procesos, si hay algo que copiar
     * @param elegida carpeta de las copias, o vacío para la de costumbre, dentro de los datos
     */
    public Copias(Base base, Consumer<Path> copiarProcesos, Path datos, Supplier<String> elegida, Clock reloj) {
        this.base = base;
        this.copiarProcesos = copiarProcesos;
        this.datos = datos;
        this.elegida = elegida;
        this.reloj = reloj;
    }

    public Path carpeta() {
        return elegida.get().isBlank() ? datos.resolve("copias") : Path.of(elegida.get());
    }

    public synchronized Copia hacer() {
        String nombre = "cuadro-" + LocalDateTime.now(reloj).format(MARCA) + ".zip";
        try {
            Path taller = Files.createTempDirectory(Files.createDirectories(datos), "copia");
            Path parcial = null;
            try {
                Files.createDirectories(carpeta());
                base.ejecutar("VACUUM INTO ?", taller.resolve(BASE));
                copiarProcesos.accept(taller.resolve(PROCESOS));
                parcial = Files.createTempFile(carpeta(), "copia", ".tmp");
                try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(parcial))) {
                    for (String n : List.of(BASE, PROCESOS)) {
                        if (!Files.exists(taller.resolve(n))) continue;
                        zip.putNextEntry(new ZipEntry(n));
                        Files.copy(taller.resolve(n), zip);
                    }
                }
                Files.move(parcial, carpeta().resolve(nombre), StandardCopyOption.REPLACE_EXISTING);
            } finally {
                if (parcial != null) Files.deleteIfExists(parcial);
                borrar(taller);
            }
            for (Copia vieja : listar().stream().skip(CONSERVAR).toList()) Files.delete(ruta(vieja.nombre()));
            return listar().stream().filter(c -> c.nombre().equals(nombre)).findFirst().orElseThrow();
        } catch (IOException e) {
            throw new ErrorUso("No se ha podido hacer la copia de seguridad. " + e.getMessage());
        }
    }

    /** De la más reciente a la más antigua. */
    public List<Copia> listar() {
        if (!Files.isDirectory(carpeta())) return List.of();
        try (Stream<Path> archivos = Files.list(carpeta())) {
            return archivos.filter(a -> a.getFileName().toString().matches(NOMBRE)).sorted(Comparator.reverseOrder()).map(a -> {
                try {
                    return new Copia(a.getFileName().toString(), Files.getLastModifiedTime(a).toMillis() / 1000, Files.size(a));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Path ruta(String nombre) {
        Path ruta = carpeta().resolve(nombre.matches(NOMBRE) ? nombre : "-");
        if (!Files.isRegularFile(ruta)) throw new ErrorUso("Esa copia ya no existe");
        return ruta;
    }

    /** Comprueba una copia y la deja preparada para la próxima vez que se abra la aplicación. */
    public synchronized void preparar(InputStream copia) {
        try {
            Path taller = Files.createTempDirectory(datos, "copia");
            try {
                Path zip = taller.resolve(PENDIENTE);
                Files.copy(copia, zip);
                extraer(zip, taller);
                comprobar(taller.resolve(BASE));
                Files.move(zip, datos.resolve(PENDIENTE), StandardCopyOption.REPLACE_EXISTING);
            } finally {
                borrar(taller);
            }
        } catch (IOException e) {
            throw new ErrorUso("No se ha podido leer la copia de seguridad. " + e.getMessage());
        }
    }

    public boolean preparada() {
        return Files.exists(datos.resolve(PENDIENTE));
    }

    public void cancelar() {
        try {
            Files.deleteIfExists(datos.resolve(PENDIENTE));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void comprobar(Path archivo) {
        if (!Files.exists(archivo)) throw new ErrorUso("Ese archivo no es una copia de seguridad de esta aplicación");
        int actual = base.consultar("PRAGMA user_version", r -> r.getInt(1)).getFirst();
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + archivo); Statement s = c.createStatement()) {
            if (!"ok".equals(leer(s, "PRAGMA integrity_check"))) throw new ErrorUso("La copia de seguridad está dañada");
            if (Integer.parseInt(leer(s, "PRAGMA user_version")) > actual) throw new ErrorUso("La copia es de una versión más nueva de la aplicación. Actualízala antes");
            if (leer(s, "SELECT count(*) FROM usuario").equals("0")) throw new ErrorUso("Ese archivo no es una copia de seguridad de esta aplicación");
        } catch (SQLException e) {
            throw new ErrorUso("Ese archivo no es una copia de seguridad de esta aplicación");
        }
    }

    private static String leer(Statement s, String sql) throws SQLException {
        try (ResultSet r = s.executeQuery(sql)) {
            return r.next() ? r.getString(1) : "";
        }
    }

    /**
     * Pone los datos de la copia preparada, si la hay. Hay que llamarlo antes de abrir las bases.
     *
     * <p>Los datos que había se guardan aparte. Si se corta a medias, se termina la vez siguiente.
     */
    public static void recuperar(Path datos, Clock reloj) throws IOException {
        Path pendiente = datos.resolve(PENDIENTE);
        if (!Files.exists(pendiente)) return;
        Path taller = datos.resolve("recuperando");
        borrar(taller);
        extraer(pendiente, Files.createDirectory(taller));
        if (Files.exists(taller.resolve(PROCESOS))) extraer(taller.resolve(PROCESOS), taller);
        Path anterior = Files.createDirectories(datos.resolve("copias").resolve("antes-de-recuperar-" + LocalDateTime.now(reloj).format(MARCA)));
        for (String n : List.of(BASE, BASE + "-wal", BASE + "-shm", ARCHIVO_PROCESOS))
            if (Files.exists(datos.resolve(n))) Files.move(datos.resolve(n), anterior.resolve(n), StandardCopyOption.REPLACE_EXISTING);
        for (String n : List.of(ARCHIVO_PROCESOS, BASE))
            if (Files.exists(taller.resolve(n))) Files.move(taller.resolve(n), datos.resolve(n));
        Files.delete(pendiente);
        borrar(taller);
    }

    /** Solo saca los archivos que conoce, así que el zip no puede escribir en otro sitio. */
    private static void extraer(Path origen, Path destino) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(origen))) {
            for (ZipEntry e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
                if (List.of(BASE, PROCESOS, ARCHIVO_PROCESOS).contains(e.getName())) Files.copy(zip, destino.resolve(e.getName()));
            }
        } catch (ZipException e) {
            throw new ErrorUso("Ese archivo no es una copia de seguridad de esta aplicación");
        }
    }

    private static void borrar(Path carpeta) throws IOException {
        if (!Files.exists(carpeta)) return;
        try (Stream<Path> todo = Files.walk(carpeta)) {
            for (Path p : todo.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
        }
    }
}
