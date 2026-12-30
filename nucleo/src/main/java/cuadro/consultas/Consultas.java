package cuadro.consultas;

import cuadro.datos.Base;
import cuadro.util.ErrorUso;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Consultas SQL guardadas, sobre los datos de la aplicación o los de otra base. Solo pueden leer. */
public final class Consultas implements AutoCloseable {
    public enum Grafico { TABLA, BARRAS, LINEAS, AREA, TARTA }

    /** @param conClave si tiene contraseña guardada, que no se devuelve nunca */
    public record Fuente(Long id, String nombre, String url, String usuario, boolean conClave) {}

    /** @param etiqueta columna de los nombres; @param valor columna de los números */
    public record Serie(String etiqueta, String valor) {}

    /** @param fuente null para los datos de la aplicación; @param paraTodos si la puede ver quien no la administra */
    public record Consulta(Long id, String nombre, Long fuente, String sql, Grafico grafico, boolean paraTodos, List<Serie> series) {}

    /** @param cortado si había más filas de las que se enseñan */
    public record Resultado(List<String> columnas, List<List<Object>> filas, boolean cortado) {}

    /** Lo que hace falta para conectarse a una fuente. */
    public record Acceso(String url, String usuario, String clave, String controladores) {}

    private static final int FILAS_MAXIMAS = 5_000;
    private static final int SEGUNDOS_MAXIMOS = 30;
    /** Guardan contraseñas, notas privadas o respuestas anónimas. */
    private static final Set<String> RESERVADAS = Set.of("usuario", "servidor_correo", "servidor_archivos", "directorio", "llave", "correo", "fuente", "nota", "evaluacion_respuesta");

    private final Base base;
    private final Controladores controladores;
    private final ScheduledExecutorService vigilante = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().factory());

    private final Path carpeta;

    /** @param controladores carpeta con los controladores de otras bases de datos */
    public Consultas(Base base, Path controladores) {
        this.base = base;
        this.carpeta = controladores;
        this.controladores = new Controladores(controladores);
    }

    public List<Fuente> fuentes() {
        return base.consultar("SELECT id, nombre, url, usuario, clave <> '' FROM fuente ORDER BY nombre",
                r -> new Fuente(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getBoolean(5)));
    }

    /** Antes de guardarla comprueba que se puede abrir. Una clave vacía conserva la anterior si no cambian la dirección ni el usuario. */
    public void guardarFuente(Fuente f, String clave) {
        if (f.nombre().isBlank()) throw new ErrorUso("Falta el nombre");
        if (!f.url().startsWith("jdbc:")) throw new ErrorUso("La dirección tiene que empezar por jdbc:");
        String definitiva = !clave.isEmpty() || f.id() == null ? clave
                : base.consultar("SELECT clave FROM fuente WHERE id = ? AND url = ? AND usuario = ?", r -> r.getString(1), f.id(), f.url(), f.usuario())
                        .stream().findFirst().orElse("");
        try {
            controladores.abrir(f.url(), f.usuario(), definitiva).close();
        } catch (SQLException e) {
            throw fallo(e);
        }
        base.transaccion(() -> {
            if (!base.consultar("SELECT 1 FROM fuente WHERE nombre = ? AND id IS NOT ?", _ -> true, f.nombre(), f.id()).isEmpty())
                throw new ErrorUso("Ya existe ese nombre");
            return f.id() == null
                    ? base.ejecutar("INSERT INTO fuente (nombre, url, usuario, clave) VALUES (?, ?, ?, ?)", f.nombre(), f.url(), f.usuario(), definitiva)
                    : base.ejecutar("UPDATE fuente SET nombre = ?, url = ?, usuario = ?, clave = ? WHERE id = ?", f.nombre(), f.url(), f.usuario(), definitiva, f.id());
        });
    }

    public void borrarFuente(long id) {
        borrar("fuente", id, "No se puede eliminar porque la usa una consulta");
    }

    /** @param todas si se incluyen las que no son para todas las cuentas */
    public List<Consulta> listar(boolean todas) {
        return base.transaccion(() -> base.consultar("SELECT id, nombre, fuente, sql, grafico, para_todos FROM consulta WHERE para_todos >= ? ORDER BY nombre",
                r -> new Consulta(r.getLong(1), r.getString(2), r.getObject(3) == null ? null : r.getLong(3), r.getString(4),
                        Grafico.valueOf(r.getString(5)), r.getBoolean(6), series(r.getLong(1))), todas ? 0 : 1));
    }

    public long guardar(Consulta c) {
        if (c.nombre().isBlank()) throw new ErrorUso("Falta el nombre");
        if (c.sql().isBlank()) throw new ErrorUso("Falta la consulta");
        if (c.grafico() != Grafico.TABLA && c.series().isEmpty()) throw new ErrorUso("Elige al menos una columna de nombres y otra de valores");
        return base.transaccion(() -> {
            if (!base.consultar("SELECT 1 FROM consulta WHERE nombre = ? AND id IS NOT ?", _ -> true, c.nombre(), c.id()).isEmpty())
                throw new ErrorUso("Ya existe ese nombre");
            long id = guardarFila(c);
            base.ejecutar("DELETE FROM consulta_serie WHERE consulta = ?", id);
            for (int i = 0; i < c.series().size(); i++)
                base.ejecutar("INSERT INTO consulta_serie (consulta, posicion, etiqueta, valor) VALUES (?, ?, ?, ?)", id, i,
                        c.series().get(i).etiqueta(), c.series().get(i).valor());
            return id;
        });
    }

    public void borrar(long id) {
        borrar("consulta", id, "No se puede eliminar porque la usa un espacio de trabajo");
    }

    /** Hace una consulta guardada. */
    public Resultado hacer(long id, boolean todas) {
        Consulta c = listar(todas).stream().filter(x -> x.id() == id).findFirst().orElseThrow(() -> new ErrorUso("Esa consulta ya no existe"));
        return hacer(c.fuente(), c.sql());
    }

    public Resultado hacer(Long fuente, String sql) {
        AtomicBoolean cancelada = new AtomicBoolean();
        try (Connection c = abrir(fuente)) {
            if (fuente == null) comprobarPropia(c, sql);
            c.setAutoCommit(false);
            try (Statement s = c.createStatement()) {
                var limite = vigilante.schedule(() -> {
                    cancelada.set(true);
                    s.cancel();
                    return null;
                }, SEGUNDOS_MAXIMOS, TimeUnit.SECONDS);
                try (ResultSet r = s.executeQuery(sql)) {
                    return leer(r);
                } finally {
                    limite.cancel(false);
                }
            } finally {
                c.rollback();
            }
        } catch (SQLException e) {
            if (cancelada.get()) throw new ErrorUso("La consulta ha tardado más de " + SEGUNDOS_MAXIMOS + " segundos");
            throw fallo(e);
        }
    }

    /** Tablas y columnas que se pueden consultar. */
    public List<String> tablas(Long fuente) {
        try (Connection c = abrir(fuente)) {
            List<String> tablas = new ArrayList<>();
            try (ResultSet r = c.getMetaData().getTables(c.getCatalog(), c.getSchema(), "%", new String[] {"TABLE", "VIEW"})) {
                while (r.next()) tablas.add(r.getString("TABLE_NAME"));
            }
            if (fuente == null) tablas.removeAll(RESERVADAS);
            List<String> todas = new ArrayList<>();
            for (String tabla : tablas) {
                List<String> columnas = new ArrayList<>();
                try (ResultSet r = c.getMetaData().getColumns(c.getCatalog(), c.getSchema(), tabla, "%")) {
                    while (r.next()) if (r.getString("TABLE_NAME").equals(tabla)) columnas.add(r.getString("COLUMN_NAME"));
                }
                todas.add(tabla + " (" + String.join(", ", columnas) + ")");
            }
            return todas;
        } catch (SQLException e) {
            throw fallo(e);
        }
    }

    @Override
    public void close() {
        vigilante.shutdownNow();
    }

    public Acceso acceso(long fuente) {
        return base.consultar("SELECT url, usuario, clave FROM fuente WHERE id = ?",
                r -> new Acceso(r.getString(1), r.getString(2), r.getString(3), carpeta.toString()), fuente)
                .stream().findFirst().orElseThrow(() -> new ErrorUso("Esa fuente de datos ya no existe"));
    }

    private Connection abrir(Long fuente) throws SQLException {
        if (fuente == null) return base.abrirLectura();
        Acceso a = acceso(fuente);
        return controladores.abrir(a.url(), a.usuario(), a.clave());
    }

    /**
     * Pregunta a SQLite qué tablas abriría la consulta y la rechaza si alguna es reservada. Así da igual cómo se escriba o a
     * través de qué vista se llegue.
     */
    private static void comprobarPropia(Connection c, String sql) throws SQLException {
        if (!sql.strip().matches("(?is)(select|with|values)\\b.*")) throw new ErrorUso("La consulta tiene que empezar por SELECT o WITH");
        Set<Integer> reservadas = new java.util.HashSet<>();
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT rootpage, tbl_name FROM sqlite_schema WHERE rootpage > 0")) {
            while (r.next()) if (RESERVADAS.contains(r.getString(2))) reservadas.add(r.getInt(1));
        }
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("EXPLAIN " + sql)) {
            while (r.next())
                if (Set.of("OpenRead", "ReopenIdx", "OpenWrite").contains(r.getString("opcode")) && r.getInt("p3") == 0 && reservadas.contains(r.getInt("p2")))
                    throw new ErrorUso("Esa tabla guarda datos privados y no se puede consultar");
        }
    }

    private static Resultado leer(ResultSet r) throws SQLException {
        var datos = r.getMetaData();
        List<String> columnas = new ArrayList<>();
        for (int i = 1; i <= datos.getColumnCount(); i++) columnas.add(datos.getColumnLabel(i));
        List<List<Object>> filas = new ArrayList<>();
        while (r.next()) {
            if (filas.size() == FILAS_MAXIMAS) return new Resultado(columnas, filas, true);
            List<Object> fila = new ArrayList<>();
            for (int i = 1; i <= columnas.size(); i++) fila.add(valor(r.getObject(i)));
            filas.add(fila);
        }
        return new Resultado(columnas, filas, false);
    }

    private static Object valor(Object v) {
        return switch (v) {
            case null -> null;
            case Boolean b -> b;
            case Double d when !Double.isFinite(d) -> null;
            case Float f when !Float.isFinite(f) -> null;
            case Number n -> new BigDecimal(n.toString());
            case byte[] b -> b.length + " bytes";
            default -> v.toString();
        };
    }

    private List<Serie> series(long consulta) {
        return base.consultar("SELECT etiqueta, valor FROM consulta_serie WHERE consulta = ? ORDER BY posicion", r -> new Serie(r.getString(1), r.getString(2)), consulta);
    }

    private long guardarFila(Consulta c) {
        if (c.id() == null) {
            base.ejecutar("INSERT INTO consulta (nombre, fuente, sql, grafico, para_todos) VALUES (?, ?, ?, ?, ?)", c.nombre(), c.fuente(), c.sql(), c.grafico(), c.paraTodos() ? 1 : 0);
            return base.consultar("SELECT last_insert_rowid()", r -> r.getLong(1)).getFirst();
        }
        if (base.ejecutar("UPDATE consulta SET nombre = ?, fuente = ?, sql = ?, grafico = ?, para_todos = ? WHERE id = ?",
                c.nombre(), c.fuente(), c.sql(), c.grafico(), c.paraTodos() ? 1 : 0, c.id()) == 0) throw new ErrorUso("Esa consulta ya no existe");
        return c.id();
    }

    private void borrar(String tabla, long id, String motivo) {
        try {
            base.ejecutar("DELETE FROM " + tabla + " WHERE id = ?", id);
        } catch (Base.ErrorDatos e) {
            throw e.enUso() ? new ErrorUso(motivo) : e;
        }
    }

    private static ErrorUso fallo(SQLException e) {
        return new ErrorUso("La base de datos responde: " + e.getMessage());
    }
}
