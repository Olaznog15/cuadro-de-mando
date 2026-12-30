package cuadro.mejora;

import cuadro.cuadromando.CuadroMando.Opcion;
import cuadro.datos.Base;
import cuadro.procesos.Aprobaciones;
import cuadro.procesos.Aprobaciones.Decision;
import cuadro.procesos.Tramite;
import cuadro.seguridad.Usuarios.Usuario;
import cuadro.util.ErrorUso;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Evaluaciones de 360 grados: varias personas puntúan a otras con las mismas preguntas. */
public final class Evaluaciones {
    /** @param id null al crear o editar la evaluación */
    public record Pregunta(Long id, String nombre, String descripcion) {}

    public record Nivel(int valor, String nombre) {}

    public record Datos(String nombre, int anio, String descripcion, List<Pregunta> preguntas, List<Nivel> niveles,
            List<Long> evaluados, List<Long> evaluadores) {}

    public record Evaluacion(long id, Datos datos, boolean publicada) {}

    /** Lo que tiene que responder una persona. */
    public record Encargo(long evaluacion, String nombre, Opcion evaluado, boolean respondido) {}

    public record Respuesta(long pregunta, int valor, String comentario) {}

    /** @param media null si nadie ha respondido @param votos cuántas personas eligieron cada nivel, en el orden de los niveles */
    public record Resultado(String pregunta, BigDecimal media, List<Integer> votos, List<String> comentarios) {}

    /** @param respuestas personas que han respondido @param encargos personas que tienen que responder */
    public record Informe(List<Resultado> resultados, int respuestas, int encargos) {}

    private static final int NIVELES_MAXIMOS = 10;
    private static final int PREGUNTAS_MAXIMAS = 50;

    private final Base base;
    private final Aprobaciones aprobaciones;

    public Evaluaciones(Base base, Aprobaciones aprobaciones) {
        this.base = base;
        this.aprobaciones = aprobaciones;
    }

    public List<Evaluacion> listar() {
        return base.transaccion(() -> base.consultar("SELECT id FROM evaluacion ORDER BY anio DESC, id DESC", r -> r.getLong(1)).stream().map(this::leer).toList());
    }

    public Evaluacion leer(long id) {
        return base.transaccion(() -> base.consultar("SELECT nombre, anio, descripcion, publicada FROM evaluacion WHERE id = ?",
                r -> new Evaluacion(id, new Datos(r.getString(1), r.getInt(2), r.getString(3),
                        base.consultar("SELECT id, nombre, descripcion FROM evaluacion_pregunta WHERE evaluacion = ? ORDER BY id",
                                p -> new Pregunta(p.getLong(1), p.getString(2), p.getString(3)), id),
                        base.consultar("SELECT valor, nombre FROM evaluacion_nivel WHERE evaluacion = ? ORDER BY valor", n -> new Nivel(n.getInt(1), n.getString(2)), id),
                        base.consultar("SELECT DISTINCT evaluado FROM evaluacion_asignacion WHERE evaluacion = ? ORDER BY 1", e -> e.getLong(1), id),
                        base.consultar("SELECT DISTINCT evaluador FROM evaluacion_asignacion WHERE evaluacion = ? ORDER BY 1", e -> e.getLong(1), id)),
                        r.getBoolean(4)), id).stream().findFirst().orElseThrow(Evaluaciones::noExiste));
    }

    /** @param id null para crear una nueva */
    public long guardar(Long id, Datos d) {
        comprobar(d);
        return base.transaccion(() -> {
            if (id != null) comprobarEditable(id);
            if (!base.consultar("SELECT 1 FROM evaluacion WHERE nombre = ? AND id IS NOT ?", _ -> true, d.nombre(), id).isEmpty())
                throw new ErrorUso("Ya existe una evaluación con ese nombre");
            if (id == null) base.ejecutar("INSERT INTO evaluacion (nombre, anio, descripcion) VALUES (?, ?, ?)", d.nombre(), d.anio(), d.descripcion());
            else base.ejecutar("UPDATE evaluacion SET nombre = ?, anio = ?, descripcion = ? WHERE id = ?", d.nombre(), d.anio(), d.descripcion(), id);
            long evaluacion = id == null ? base.consultar("SELECT last_insert_rowid()", r -> r.getLong(1)).getFirst() : id;
            // Sin publicar todavía no hay respuestas, así que se puede rehacer entera.
            for (String tabla : List.of("pregunta", "nivel", "asignacion")) base.ejecutar("DELETE FROM evaluacion_" + tabla + " WHERE evaluacion = ?", evaluacion);
            d.preguntas().forEach(p -> base.ejecutar("INSERT INTO evaluacion_pregunta (evaluacion, nombre, descripcion) VALUES (?, ?, ?)", evaluacion, p.nombre(), p.descripcion()));
            d.niveles().forEach(n -> base.ejecutar("INSERT INTO evaluacion_nivel (evaluacion, valor, nombre) VALUES (?, ?, ?)", evaluacion, n.valor(), n.nombre()));
            for (long evaluado : Set.copyOf(d.evaluados())) for (long evaluador : Set.copyOf(d.evaluadores()))
                if (base.ejecutar("""
                        INSERT INTO evaluacion_asignacion (evaluacion, evaluado, evaluador)
                        SELECT ?, a.id, b.id FROM empleado a, empleado b WHERE a.id = ? AND b.id = ?""", evaluacion, evaluado, evaluador) == 0)
                    throw new ErrorUso("No existe ese empleado");
            return evaluacion;
        });
    }

    public void borrar(long id) {
        base.transaccion(() -> {
            aprobaciones.comprobarParado(Tramite.EVALUACION, id);
            if (base.ejecutar("DELETE FROM evaluacion WHERE id = ?", id) == 0) throw noExiste();
            aprobaciones.olvidar(Tramite.EVALUACION, id);
            return null;
        });
    }

    public void solicitar(long id, Usuario usuario) {
        comprobarEditable(id);
        aprobaciones.iniciar(Tramite.EVALUACION, id, usuario);
    }

    /** Al aprobar el último paso, la evaluación se publica y ya se puede responder. */
    public void responder(long id, String paso, Decision decision, Usuario usuario) {
        aprobaciones.responder(Tramite.EVALUACION, id, paso, decision, usuario, aprobado -> {
            if (aprobado) base.ejecutar("UPDATE evaluacion SET publicada = 1 WHERE id = ?", id);
        });
    }

    public List<Encargo> encargos(long evaluador) {
        return base.consultar("""
                SELECT v.id, v.nombre, e.id, e.nombre, EXISTS (SELECT 1 FROM evaluacion_respuesta WHERE asignacion = a.id)
                FROM evaluacion_asignacion a JOIN evaluacion v ON v.id = a.evaluacion JOIN empleado e ON e.id = a.evaluado
                WHERE a.evaluador = ? AND v.publicada = 1 ORDER BY v.anio DESC, v.id DESC, e.nombre""",
                r -> new Encargo(r.getLong(1), r.getString(2), new Opcion(r.getLong(3), r.getString(4)), r.getBoolean(5)), evaluador);
    }

    /** Lo que ya respondió esa persona, para poder corregirlo. */
    public List<Respuesta> respuestas(long evaluacion, long evaluado, long evaluador) {
        return base.consultar("SELECT pregunta, valor, comentario FROM evaluacion_respuesta WHERE asignacion = ? ORDER BY pregunta",
                r -> new Respuesta(r.getLong(1), r.getInt(2), r.getString(3)), asignacion(evaluacion, evaluado, evaluador));
    }

    public void evaluar(long evaluacion, long evaluado, long evaluador, List<Respuesta> respuestas) {
        base.transaccion(() -> {
            long asignacion = asignacion(evaluacion, evaluado, evaluador);
            Datos d = leer(evaluacion).datos();
            if (respuestas.size() != d.preguntas().size() || !respuestas.stream().map(Respuesta::pregunta).collect(Collectors.toSet())
                    .equals(d.preguntas().stream().map(Pregunta::id).collect(Collectors.toSet()))) throw new ErrorUso("Responde todas las preguntas");
            Set<Integer> valores = d.niveles().stream().map(Nivel::valor).collect(Collectors.toSet());
            if (!respuestas.stream().allMatch(r -> valores.contains(r.valor()))) throw new ErrorUso("Elige uno de los niveles de la evaluación");
            base.ejecutar("DELETE FROM evaluacion_respuesta WHERE asignacion = ?", asignacion);
            respuestas.forEach(r -> base.ejecutar("INSERT INTO evaluacion_respuesta (asignacion, pregunta, valor, comentario) VALUES (?, ?, ?, ?)",
                    asignacion, r.pregunta(), r.valor(), r.comentario()));
            return null;
        });
    }

    /** No dice quién ha puesto cada nota. Como en bamboobsc, la media se redondea a un decimal. */
    public Informe informe(long evaluacion, long evaluado) {
        return base.transaccion(() -> {
            record Voto(long asignacion, long pregunta, int valor, String comentario) {}
            Datos d = leer(evaluacion).datos();
            List<Voto> votos = base.consultar("""
                    SELECT r.asignacion, r.pregunta, r.valor, r.comentario FROM evaluacion_respuesta r JOIN evaluacion_asignacion a ON a.id = r.asignacion
                    WHERE a.evaluacion = ? AND a.evaluado = ? ORDER BY r.comentario""", r -> new Voto(r.getLong(1), r.getLong(2), r.getInt(3), r.getString(4)), evaluacion, evaluado);
            int encargos = base.consultar("SELECT count(*) FROM evaluacion_asignacion WHERE evaluacion = ? AND evaluado = ?", r -> r.getInt(1), evaluacion, evaluado).getFirst();
            Map<Long, List<Voto>> porPregunta = votos.stream().collect(Collectors.groupingBy(Voto::pregunta));
            return new Informe(d.preguntas().stream().map(p -> {
                List<Voto> suyos = porPregunta.getOrDefault(p.id(), List.of());
                BigDecimal suma = BigDecimal.valueOf(suyos.stream().mapToLong(Voto::valor).sum());
                return new Resultado(p.nombre(), suyos.isEmpty() ? null : suma.divide(BigDecimal.valueOf(suyos.size()), 1, RoundingMode.HALF_UP),
                        d.niveles().stream().map(n -> (int) suyos.stream().filter(v -> v.valor() == n.valor()).count()).toList(),
                        suyos.stream().map(Voto::comentario).filter(c -> !c.isBlank()).toList());
            }).toList(), (int) votos.stream().map(Voto::asignacion).distinct().count(), encargos);
        });
    }

    private static void comprobar(Datos d) {
        if (d.nombre().isBlank()) throw new ErrorUso("Falta el nombre");
        if (d.preguntas().isEmpty() || d.preguntas().size() > PREGUNTAS_MAXIMAS) throw new ErrorUso("Tiene que haber entre 1 y " + PREGUNTAS_MAXIMAS + " preguntas");
        if (d.niveles().isEmpty() || d.niveles().size() > NIVELES_MAXIMOS) throw new ErrorUso("Tiene que haber entre 1 y " + NIVELES_MAXIMOS + " niveles");
        if (d.preguntas().stream().anyMatch(p -> p.nombre().isBlank()) || d.niveles().stream().anyMatch(n -> n.nombre().isBlank()))
            throw new ErrorUso("Hay una pregunta o un nivel sin nombre");
        if (d.niveles().stream().map(Nivel::valor).distinct().count() < d.niveles().size()) throw new ErrorUso("Hay dos niveles con el mismo valor");
        if (d.evaluados().isEmpty() || d.evaluadores().isEmpty()) throw new ErrorUso("Elige a quién se evalúa y quién evalúa");
    }

    private void comprobarEditable(long id) {
        if (leer(id).publicada()) throw new ErrorUso("La evaluación ya está publicada y no se puede cambiar");
    }

    private long asignacion(long evaluacion, long evaluado, long evaluador) {
        return base.consultar("""
                SELECT a.id FROM evaluacion_asignacion a JOIN evaluacion e ON e.id = a.evaluacion
                WHERE a.evaluacion = ? AND a.evaluado = ? AND a.evaluador = ? AND e.publicada = 1""", r -> r.getLong(1), evaluacion, evaluado, evaluador)
                .stream().findFirst().orElseThrow(() -> new ErrorUso("No tienes que responder esa evaluación"));
    }

    private static ErrorUso noExiste() {
        return new ErrorUso("Esa evaluación ya no existe");
    }
}
