package cuadro.datos;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;

/**
 * Acceso a la base de datos SQLite de una organización.
 *
 * <p>Usa una sola conexión y atiende las peticiones de una en una, suficiente para una copia instalada.
 */
public final class Base implements AutoCloseable {
    /** Lee una fila del resultado. */
    @FunctionalInterface
    public interface Lector<T> {
        T leer(ResultSet fila) throws SQLException;
    }

    /** Fallo al usar la base de datos. */
    public static final class ErrorDatos extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private final boolean enUso;

        ErrorDatos(SQLException causa) {
            super(causa);
            enUso = causa instanceof SQLiteException e && e.getResultCode() == SQLiteErrorCode.SQLITE_CONSTRAINT_FOREIGNKEY;
        }

        /** No se ha podido borrar o guardar porque rompería un enlace con otros datos. */
        public boolean enUso() {
            return enUso;
        }
    }

    private final Path archivo;
    private final Connection conexion;
    private final ReentrantLock turno = new ReentrantLock();

    public Base(Path archivo) {
        this.archivo = archivo;
        try {
            Files.createDirectories(archivo.toAbsolutePath().getParent());
            conexion = DriverManager.getConnection("jdbc:sqlite:" + archivo);
            try (Statement s = conexion.createStatement()) {
                s.execute("PRAGMA journal_mode = WAL");
                s.execute("PRAGMA synchronous = FULL");
                s.execute("PRAGMA foreign_keys = ON");
                s.execute("PRAGMA busy_timeout = 5000");
            }
            actualizarEsquema();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (SQLException e) {
            throw new ErrorDatos(e);
        }
    }

    /** Otra conexión a los mismos datos, que no puede cambiarlos y no hace esperar a las demás. */
    public Connection abrirLectura() throws SQLException {
        SQLiteConfig opciones = new SQLiteConfig();
        opciones.setReadOnly(true);
        opciones.setBusyTimeout(5000);
        return opciones.createConnection("jdbc:sqlite:" + archivo);
    }

    public <T> List<T> consultar(String sql, Lector<T> lector, Object... valores) {
        turno.lock();
        try (PreparedStatement s = preparar(sql, valores); ResultSet r = s.executeQuery()) {
            List<T> filas = new ArrayList<>();
            while (r.next()) filas.add(lector.leer(r));
            return filas;
        } catch (SQLException e) {
            throw new ErrorDatos(e);
        } finally {
            turno.unlock();
        }
    }

    /** @return filas afectadas */
    public int ejecutar(String sql, Object... valores) {
        turno.lock();
        try (PreparedStatement s = preparar(sql, valores)) {
            return s.executeUpdate();
        } catch (SQLException e) {
            throw new ErrorDatos(e);
        } finally {
            turno.unlock();
        }
    }

    /** Ejecuta todo o nada. Si ya hay una transacción abierta, se une a ella. */
    public <T> T transaccion(Supplier<T> trabajo) {
        turno.lock();
        try {
            if (!conexion.getAutoCommit()) return trabajo.get();
            conexion.setAutoCommit(false);
            try {
                T resultado = trabajo.get();
                conexion.commit();
                return resultado;
            } catch (RuntimeException | Error e) {
                conexion.rollback();
                throw e;
            } finally {
                conexion.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new ErrorDatos(e);
        } finally {
            turno.unlock();
        }
    }

    /** Ejecuta un archivo SQL incluido en la aplicación. */
    public void ejecutarRecurso(String ruta) {
        String sql = leerRecurso(ruta);
        transaccion(() -> {
            try (Statement s = conexion.createStatement()) {
                return s.executeUpdate(sql); // SQLite ejecuta todas las instrucciones del texto
            } catch (SQLException e) {
                throw new ErrorDatos(e);
            }
        });
    }

    public static String leerRecurso(String ruta) {
        try (InputStream entrada = Base.class.getResourceAsStream(ruta)) {
            if (entrada == null) throw new IllegalArgumentException("Falta el recurso " + ruta);
            return new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void close() {
        turno.lock();
        try {
            conexion.close();
        } catch (SQLException e) {
            throw new ErrorDatos(e);
        } finally {
            turno.unlock();
        }
    }

    private PreparedStatement preparar(String sql, Object... valores) throws SQLException {
        PreparedStatement s = conexion.prepareStatement(sql);
        for (int i = 0; i < valores.length; i++) {
            Object v = valores[i];
            s.setObject(i + 1, v instanceof BigDecimal n ? n.toPlainString()
                    : v == null || v instanceof Number || v instanceof byte[] ? v : v.toString());
        }
        return s;
    }

    /** Aplica los archivos esquema/001.sql, 002.sql... que falten. Los publicados no se modifican nunca. */
    private void actualizarEsquema() {
        int version = consultar("PRAGMA user_version", r -> r.getInt(1)).getFirst();
        while (true) {
            int siguiente = ++version;
            String ruta = "/esquema/%03d.sql".formatted(siguiente);
            if (Base.class.getResource(ruta) == null) {
                if (siguiente == 1) throw new IllegalStateException("Falta el esquema de la base de datos");
                return;
            }
            transaccion(() -> {
                ejecutarRecurso(ruta);
                return ejecutar("PRAGMA user_version = " + siguiente);
            });
        }
    }
}
