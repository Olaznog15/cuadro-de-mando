package cuadro.cuadromando;

import cuadro.calculo.Frecuencia;
import cuadro.cuadromando.Informe.Nodo;
import cuadro.datos.Base;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Guarda la puntuación de cada día para ver cómo cambia. Un día sin guardar es un hueco, no un 0. */
public final class Historico {
    /** De arriba abajo, como en el informe. */
    public enum Nivel { VISION, PERSPECTIVA, OBJETIVO, KPI }

    /** @param valores uno por día, null si ese día no se guardó */
    public record Serie(String nombre, List<BigDecimal> valores) {}

    /** Puntuación guardada de un elemento. */
    public record Punto(Nivel nivel, long vision, String nombre, LocalDate fecha, BigDecimal valor) {}

    public static final int DIAS = 31;

    private static final String ELEMENTOS = """
            SELECT 'VISION' AS nivel, id, nombre, id AS vision FROM vision
            UNION ALL SELECT 'PERSPECTIVA', id, nombre, vision FROM perspectiva
            UNION ALL SELECT 'OBJETIVO', o.id, o.nombre, p.vision FROM objetivo o JOIN perspectiva p ON p.id = o.perspectiva
            UNION ALL SELECT 'KPI', k.id, k.nombre, p.vision FROM kpi k JOIN objetivo o ON o.id = k.objetivo_estrategico
              JOIN perspectiva p ON p.id = o.perspectiva WHERE k.activo = 1""";

    private record Alcance(Frecuencia frecuencia, Long departamento, Long empleado) {}

    private final Base base;
    private final CuadroMando cuadro;

    public Historico(Base base, CuadroMando cuadro) {
        this.base = base;
        this.cuadro = cuadro;
    }

    /** Guarda o actualiza la puntuación de hoy y borra lo que tenga más días que los indicados. */
    public void guardar(LocalDate hoy, int diasConservados) {
        var alcances = base.consultar("SELECT DISTINCT frecuencia, departamento, empleado FROM medicion",
                r -> new Alcance(Frecuencia.valueOf(r.getString(1)), id(r.getString(2)), id(r.getString(3))));
        for (var vision : cuadro.visiones()) {
            for (Alcance a : alcances) {
                base.transaccion(() -> {
                    Filtro filtro = new Filtro(a.frecuencia(), inicio(a.frecuencia(), hoy), hoy, a.departamento(), a.empleado());
                    guardar(cuadro.informe(vision.id(), filtro).vision(), 0, a, hoy);
                    return null;
                });
            }
        }
        base.ejecutar("DELETE FROM historico WHERE fecha < ?", hoy.minusDays(diasConservados));
    }

    /** Los {@value #DIAS} días que terminan en la fecha. */
    public List<Serie> leer(long vision, Nivel nivel, Frecuencia frecuencia, Long departamento, Long empleado, LocalDate hasta) {
        LocalDate desde = hasta.minusDays(DIAS - 1L);
        Map<Long, Serie> series = new LinkedHashMap<>();
        base.consultar("SELECT id, nombre FROM (" + ELEMENTOS + ") WHERE nivel = ? AND vision = ? ORDER BY id",
                r -> series.put(r.getLong(1), new Serie(r.getString(2), new ArrayList<>(java.util.Collections.nCopies(DIAS, null)))), nivel, vision);
        base.consultar("""
                SELECT elemento, fecha, valor FROM historico
                WHERE nivel = ? AND frecuencia = ? AND departamento IS ? AND empleado IS ? AND fecha BETWEEN ? AND ?""", r -> {
            Serie s = series.get(r.getLong(1));
            int dia = (int) (LocalDate.parse(r.getString(2)).toEpochDay() - desde.toEpochDay());
            return s == null ? null : s.valores().set(dia, new BigDecimal(r.getString(3)));
        }, nivel, frecuencia, departamento, empleado, desde, hasta);
        return series.values().stream().filter(s -> s.valores().stream().anyMatch(java.util.Objects::nonNull)).toList();
    }

    /** Las puntuaciones del último día guardado antes de la fecha, de arriba abajo. */
    public List<Punto> ultimoDia(LocalDate antesDe, Frecuencia frecuencia, Long departamento, Long empleado) {
        return base.consultar("SELECT e.nivel, e.vision, e.nombre, h.fecha, h.valor FROM historico h JOIN (" + ELEMENTOS + """
                ) e ON e.nivel = h.nivel AND e.id = h.elemento
                WHERE h.frecuencia = ?1 AND h.departamento IS ?2 AND h.empleado IS ?3 AND h.fecha = (SELECT max(fecha) FROM historico
                  WHERE frecuencia = ?1 AND departamento IS ?2 AND empleado IS ?3 AND fecha < ?4)
                ORDER BY e.vision, CASE e.nivel WHEN 'VISION' THEN 0 WHEN 'PERSPECTIVA' THEN 1 WHEN 'OBJETIVO' THEN 2 ELSE 3 END, e.id""",
                r -> new Punto(Nivel.valueOf(r.getString(1)), r.getLong(2), r.getString(3), LocalDate.parse(r.getString(4)), new BigDecimal(r.getString(5))),
                frecuencia, departamento, empleado, antesDe);
    }

    private void guardar(Nodo nodo, int nivel, Alcance a, LocalDate hoy) {
        if (nodo.puntuacion().tieneValor())
            base.ejecutar("""
                    INSERT INTO historico (nivel, elemento, frecuencia, departamento, empleado, fecha, valor) VALUES (?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (fecha, nivel, elemento, frecuencia, ifnull(departamento, 0), ifnull(empleado, 0))
                    DO UPDATE SET valor = excluded.valor""", Nivel.values()[nivel], nodo.id(), a.frecuencia(), a.departamento(),
                    a.empleado(), hoy, nodo.puntuacion().valor().setScale(2, RoundingMode.HALF_UP));
        nodo.hijos().forEach(h -> guardar(h, nivel + 1, a, hoy));
    }

    /** Como en bamboobsc: el día, la semana o el mes en curso, y todo el año en las demás frecuencias. */
    private static LocalDate inicio(Frecuencia frecuencia, LocalDate hoy) {
        return switch (frecuencia) {
            case DIA, SEMANA, MES -> frecuencia.inicio(hoy);
            default -> hoy.withDayOfYear(1);
        };
    }

    private static Long id(String valor) {
        return valor == null ? null : Long.valueOf(valor);
    }
}
