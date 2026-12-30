package cuadro.mejora;

import cuadro.calculo.Frecuencia;
import cuadro.cuadromando.Adjuntos.Contenido;
import cuadro.cuadromando.CuadroMando.Opcion;
import cuadro.cuadromando.Filtro;
import cuadro.datos.Base;
import cuadro.procesos.Aprobaciones;
import cuadro.procesos.Aprobaciones.Decision;
import cuadro.procesos.Tramite;
import cuadro.seguridad.Usuarios.Usuario;
import cuadro.util.ErrorUso;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Proyectos de mejora PDCA: planificar, hacer, verificar y actuar. */
public final class Proyectos {
    public enum Fase { PLANIFICAR, HACER, VERIFICAR, ACTUAR }

    /** @param id null si es nueva */
    public record Tarea(Long id, Fase fase, String nombre, String descripcion, LocalDate inicio, LocalDate fin, List<Long> empleados) {}

    /** @param mediciones las que acompañan al informe */
    public record Datos(String nombre, String descripcion, LocalDate inicio, LocalDate fin, Filtro mediciones, List<Long> departamentos,
            List<Long> empleados, List<Long> kpis, List<Tarea> tareas) {}

    /** @param cadena los proyectos de los que viene y los que continúan este, en orden */
    public record Proyecto(long id, Datos datos, boolean aprobado, List<Opcion> cadena) {}

    public record Resumen(long id, String nombre, LocalDate inicio, LocalDate fin, boolean aprobado, List<Long> departamentos, List<Long> empleados) {}

    /** @param tarea null si es de todo el proyecto */
    public record Adjunto(long id, Long tarea, String nombre) {}

    private static final String CONTINUACION = " (continuación)";
    private static final int NOMBRE_MAXIMO = 100;

    private final Base base;
    private final Aprobaciones aprobaciones;

    public Proyectos(Base base, Aprobaciones aprobaciones) {
        this.base = base;
        this.aprobaciones = aprobaciones;
    }

    public List<Resumen> listar() {
        return base.consultar("SELECT id, nombre, inicio, fin, aprobado FROM pdca ORDER BY id DESC", r -> new Resumen(r.getLong(1), r.getString(2),
                fecha(r, 3), fecha(r, 4), r.getBoolean(5), enlaces("pdca", r.getLong(1), "departamento"), enlaces("pdca", r.getLong(1), "empleado")));
    }

    public Proyecto leer(long id) {
        return base.transaccion(() -> base.consultar("""
                SELECT nombre, descripcion, inicio, fin, frecuencia, desde, hasta, departamento, empleado, aprobado FROM pdca WHERE id = ?""",
                r -> new Proyecto(id, new Datos(r.getString(1), r.getString(2), fecha(r, 3), fecha(r, 4),
                        new Filtro(Frecuencia.valueOf(r.getString(5)), fecha(r, 6), fecha(r, 7), numero(r, 8), numero(r, 9)),
                        enlaces("pdca", id, "departamento"), enlaces("pdca", id, "empleado"), enlaces("pdca", id, "kpi"), tareas(id)),
                        r.getBoolean(10), cadena(id)), id).stream().findFirst().orElseThrow(Proyectos::noExiste));
    }

    /** @param id null para crear uno nuevo */
    public long guardar(Long id, Datos d) {
        comprobar(d);
        return base.transaccion(() -> {
            if (id != null) comprobarEditable(id);
            Filtro m = d.mediciones();
            Object[] valores = {d.nombre(), d.descripcion(), d.inicio(), d.fin(), m.frecuencia(), m.desde(), m.hasta(), m.departamento(), m.empleado(), id};
            long pdca = id != null ? id : insertar("""
                    INSERT INTO pdca (nombre, descripcion, inicio, fin, frecuencia, desde, hasta, departamento, empleado, id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", valores);
            if (id != null)
                base.ejecutar("""
                        UPDATE pdca SET nombre = ?, descripcion = ?, inicio = ?, fin = ?, frecuencia = ?, desde = ?, hasta = ?,
                          departamento = ?, empleado = ? WHERE id = ?""", valores);
            ponerEnlaces("pdca", pdca, "departamento", d.departamentos());
            ponerEnlaces("pdca", pdca, "empleado", d.empleados());
            ponerKpis(pdca, d.kpis());
            guardarTareas(pdca, d.tareas());
            return pdca;
        });
    }

    public void borrar(long id) {
        base.transaccion(() -> {
            if (!base.consultar("SELECT 1 FROM pdca WHERE anterior = ?", _ -> true, id).isEmpty())
                throw new ErrorUso("No se puede eliminar porque otro proyecto lo continúa");
            aprobaciones.comprobarParado(Tramite.PDCA, id);
            if (base.ejecutar("DELETE FROM pdca WHERE id = ?", id) == 0) throw noExiste();
            aprobaciones.olvidar(Tramite.PDCA, id);
            return null;
        });
    }

    public void solicitar(long id, Usuario usuario) {
        comprobarEditable(id);
        aprobaciones.iniciar(Tramite.PDCA, id, usuario);
    }

    /** Al aprobar el último paso, el proyecto queda cerrado y, si se pide, se prepara otro que lo continúa. */
    public void responder(long id, String paso, Decision decision, Usuario usuario) {
        aprobaciones.responder(Tramite.PDCA, id, paso, decision, usuario, aprobado -> {
            if (!aprobado) return;
            base.ejecutar("UPDATE pdca SET aprobado = 1 WHERE id = ?", id);
            if (decision.seguir()) continuar(id);
        });
    }

    public List<Adjunto> adjuntos(long id) {
        return base.consultar("SELECT id, tarea, nombre FROM pdca_adjunto WHERE pdca = ? ORDER BY id",
                r -> new Adjunto(r.getLong(1), numero(r, 2), r.getString(3)), id);
    }

    public Contenido leerAdjunto(long pdca, long id) {
        return base.consultar("SELECT nombre, contenido FROM pdca_adjunto WHERE id = ? AND pdca = ?", r -> new Contenido(r.getString(1), r.getBytes(2)), id, pdca)
                .stream().findFirst().orElseThrow(() -> new ErrorUso("Ese archivo ya no existe"));
    }

    public void guardarAdjunto(long pdca, Long tarea, String nombre, byte[] contenido) {
        if (contenido.length == 0) throw new ErrorUso("El archivo está vacío");
        base.transaccion(() -> {
            comprobarEditable(pdca);
            if (tarea != null && base.consultar("SELECT 1 FROM pdca_tarea WHERE id = ? AND pdca = ?", _ -> true, tarea, pdca).isEmpty())
                throw new ErrorUso("Esa tarea ya no existe");
            return base.ejecutar("INSERT INTO pdca_adjunto (pdca, tarea, nombre, contenido) VALUES (?, ?, ?, ?)", pdca, tarea, nombre, contenido);
        });
    }

    public void borrarAdjunto(long pdca, long id) {
        comprobarEditable(pdca);
        if (base.ejecutar("DELETE FROM pdca_adjunto WHERE id = ? AND pdca = ?", id, pdca) == 0) throw new ErrorUso("Ese archivo ya no existe");
    }

    private static void comprobar(Datos d) {
        if (d.nombre().isBlank()) throw new ErrorUso("Falta el nombre");
        comprobarFechas(d.inicio(), d.fin());
        if (d.departamentos().isEmpty() || d.empleados().isEmpty() || d.kpis().isEmpty())
            throw new ErrorUso("Elige al menos un departamento, un responsable y un KPI");
        if (d.tareas().isEmpty()) throw new ErrorUso("Añade al menos una tarea");
        for (Tarea t : d.tareas()) {
            if (t.nombre().isBlank()) throw new ErrorUso("Hay una tarea sin nombre");
            comprobarFechas(t.inicio(), t.fin());
        }
    }

    private static void comprobarFechas(LocalDate inicio, LocalDate fin) {
        if (fin.isBefore(inicio)) throw new ErrorUso("Una fecha final es anterior a la inicial");
    }

    private void comprobarEditable(long id) {
        boolean aprobado = base.consultar("SELECT aprobado FROM pdca WHERE id = ?", r -> r.getBoolean(1), id).stream().findFirst().orElseThrow(Proyectos::noExiste);
        if (aprobado) throw new ErrorUso("El proyecto ya está aprobado y no se puede cambiar");
    }

    private void guardarTareas(long pdca, List<Tarea> tareas) {
        Set<Long> sobrantes = new HashSet<>(tareas(pdca).stream().map(Tarea::id).toList());
        for (Tarea t : tareas) {
            Object[] valores = {t.fase(), t.nombre(), t.descripcion(), t.inicio(), t.fin(), pdca, t.id()};
            if (t.id() != null && !sobrantes.remove(t.id())) throw new ErrorUso("Las tareas han cambiado mientras las editabas. Vuelve a abrir el proyecto");
            long id = t.id() == null ? insertar("INSERT INTO pdca_tarea (fase, nombre, descripcion, inicio, fin, pdca, id) VALUES (?, ?, ?, ?, ?, ?, ?)", valores) : t.id();
            if (t.id() != null) base.ejecutar("UPDATE pdca_tarea SET fase = ?, nombre = ?, descripcion = ?, inicio = ?, fin = ? WHERE pdca = ? AND id = ?", valores);
            ponerEnlaces("pdca_tarea", id, "empleado", t.empleados());
        }
        sobrantes.forEach(id -> base.ejecutar("DELETE FROM pdca_tarea WHERE id = ?", id));
    }

    /** Un KPI que se ha desactivado se conserva donde ya estaba, pero no se puede elegir. */
    private void ponerKpis(long pdca, List<Long> kpis) {
        List<Long> anteriores = enlaces("pdca", pdca, "kpi");
        for (long kpi : kpis) {
            if (!anteriores.contains(kpi) && base.consultar("SELECT 1 FROM kpi WHERE id = ? AND activo = 1", _ -> true, kpi).isEmpty())
                throw new ErrorUso("Un KPI elegido no existe o no está activo");
        }
        ponerEnlaces("pdca", pdca, "kpi", kpis);
    }

    private void continuar(long id) {
        Datos d = leer(id).datos();
        String nombre = d.nombre().substring(0, Math.min(d.nombre().length(), NOMBRE_MAXIMO - CONTINUACION.length())) + CONTINUACION;
        long nuevo = insertar("""
                INSERT INTO pdca (nombre, descripcion, inicio, fin, frecuencia, desde, hasta, departamento, empleado, anterior)
                SELECT ?, descripcion, inicio, fin, frecuencia, desde, hasta, departamento, empleado, id FROM pdca WHERE id = ?""", nombre, id);
        ponerEnlaces("pdca", nuevo, "departamento", d.departamentos());
        ponerEnlaces("pdca", nuevo, "empleado", d.empleados());
        ponerEnlaces("pdca", nuevo, "kpi", d.kpis());
        base.ejecutar("INSERT INTO pdca_adjunto (pdca, nombre, contenido) SELECT ?, nombre, contenido FROM pdca_adjunto WHERE pdca = ? AND tarea IS NULL", nuevo, id);
        for (Tarea t : d.tareas()) {
            long tarea = insertar("INSERT INTO pdca_tarea (pdca, fase, nombre, descripcion, inicio, fin) VALUES (?, ?, ?, ?, ?, ?)",
                    nuevo, t.fase(), t.nombre(), t.descripcion(), t.inicio(), t.fin());
            ponerEnlaces("pdca_tarea", tarea, "empleado", t.empleados());
            base.ejecutar("INSERT INTO pdca_adjunto (pdca, tarea, nombre, contenido) SELECT ?, ?, nombre, contenido FROM pdca_adjunto WHERE tarea = ?", nuevo, tarea, t.id());
        }
    }

    private List<Tarea> tareas(long pdca) {
        return base.consultar("SELECT id, fase, nombre, descripcion, inicio, fin FROM pdca_tarea WHERE pdca = ? ORDER BY inicio, id",
                r -> new Tarea(r.getLong(1), Fase.valueOf(r.getString(2)), r.getString(3), r.getString(4), fecha(r, 5), fecha(r, 6),
                        enlaces("pdca_tarea", r.getLong(1), "empleado")), pdca);
    }

    private List<Opcion> cadena(long id) {
        return base.consultar("""
                WITH RECURSIVE antes (id) AS (SELECT ? UNION SELECT p.anterior FROM pdca p JOIN antes a ON p.id = a.id WHERE p.anterior IS NOT NULL),
                  despues (id) AS (SELECT ? UNION SELECT p.id FROM pdca p JOIN despues d ON p.anterior = d.id)
                SELECT id, nombre FROM pdca WHERE id IN (SELECT id FROM antes UNION SELECT id FROM despues) ORDER BY id""",
                r -> new Opcion(r.getLong(1), r.getString(2)), id, id);
    }

    private long insertar(String sql, Object... valores) {
        base.ejecutar(sql, valores);
        return base.consultar("SELECT last_insert_rowid()", r -> r.getLong(1)).getFirst();
    }

    /** Lee una tabla que une dos, como pdca_kpi. Los nombres nunca vienen de fuera. */
    private List<Long> enlaces(String tabla, long id, String columna) {
        return base.consultar("SELECT %2$s FROM %1$s_%2$s WHERE %3$s = ? ORDER BY 1".formatted(tabla, columna, propia(tabla)), r -> r.getLong(1), id);
    }

    private void ponerEnlaces(String tabla, long id, String columna, Collection<Long> valores) {
        base.ejecutar("DELETE FROM %s_%s WHERE %s = ?".formatted(tabla, columna, propia(tabla)), id);
        for (long v : Set.copyOf(valores)) {
            if (base.ejecutar("INSERT INTO %1$s_%2$s (%3$s, %2$s) SELECT ?, id FROM %2$s WHERE id = ?".formatted(tabla, columna, propia(tabla)), id, v) == 0)
                throw new ErrorUso("Algo de lo que has elegido ya no existe. Vuelve a abrir el proyecto");
        }
    }

    private static String propia(String tabla) {
        return tabla.substring(tabla.indexOf('_') + 1);
    }

    private static LocalDate fecha(ResultSet r, int columna) throws SQLException {
        return LocalDate.parse(r.getString(columna));
    }

    private static Long numero(ResultSet r, int columna) throws SQLException {
        long n = r.getLong(columna);
        return r.wasNull() ? null : n;
    }

    private static ErrorUso noExiste() {
        return new ErrorUso("Ese proyecto ya no existe");
    }
}
