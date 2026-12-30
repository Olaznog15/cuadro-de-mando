package cuadro.cuadromando;

import cuadro.cuadromando.CuadroMando.Opcion;
import cuadro.datos.Base;
import cuadro.util.ErrorUso;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Análisis DAFO y mapa estratégico de una visión. */
public final class Estrategia {
    public enum Tipo { FORTALEZA, DEBILIDAD, OPORTUNIDAD, AMENAZA }

    public record Celda(long perspectiva, Tipo tipo, String texto) {}

    public record Dafo(List<Opcion> perspectivas, List<Celda> celdas) {}

    /** @param x null, igual que y, si nunca se ha colocado */
    public record Objetivo(long id, String nombre, String perspectiva, Integer x, Integer y) {}

    public record Posicion(long objetivo, int x, int y) {}

    public record Flecha(long origen, long destino) {}

    public record Mapa(List<Objetivo> objetivos, List<Flecha> flechas) {}

    private final Base base;

    public Estrategia(Base base) {
        this.base = base;
    }

    /** @param departamento null para toda la organización */
    public Dafo dafo(long vision, Long departamento) {
        return base.transaccion(() -> new Dafo(perspectivas(vision), base.consultar("""
                SELECT d.perspectiva, d.tipo, d.texto FROM dafo d JOIN perspectiva p ON p.id = d.perspectiva
                WHERE p.vision = ? AND d.departamento IS ?""",
                r -> new Celda(r.getLong(1), Tipo.valueOf(r.getString(2)), r.getString(3)), vision, departamento)));
    }

    /** Sustituye las celdas recibidas; las que llegan vacías se borran. */
    public void guardarDafo(long vision, Long departamento, List<Celda> celdas) {
        base.transaccion(() -> {
            Set<Long> validas = new HashSet<>(perspectivas(vision).stream().map(Opcion::id).toList());
            for (Celda c : celdas) {
                if (!validas.contains(c.perspectiva())) throw cambiado();
                base.ejecutar("DELETE FROM dafo WHERE perspectiva = ? AND departamento IS ? AND tipo = ?", c.perspectiva(), departamento, c.tipo());
                if (!c.texto().isBlank())
                    base.ejecutar("INSERT INTO dafo (perspectiva, departamento, tipo, texto) VALUES (?, ?, ?, ?)",
                            c.perspectiva(), departamento, c.tipo(), c.texto());
            }
            return null;
        });
    }

    public Mapa mapa(long vision) {
        return base.transaccion(() -> new Mapa(objetivos(vision), base.consultar("""
                SELECT f.origen, f.destino FROM mapa_flecha f JOIN objetivo o ON o.id = f.origen
                JOIN perspectiva p ON p.id = o.perspectiva WHERE p.vision = ? ORDER BY 1, 2""",
                r -> new Flecha(r.getLong(1), r.getLong(2)), vision)));
    }

    public void guardarMapa(long vision, List<Posicion> posiciones, List<Flecha> flechas) {
        base.transaccion(() -> {
            Set<Long> validos = new HashSet<>(objetivos(vision).stream().map(Objetivo::id).toList());
            if (!posiciones.stream().allMatch(p -> validos.contains(p.objetivo()))
                    || !flechas.stream().allMatch(f -> validos.contains(f.origen()) && validos.contains(f.destino()))) throw cambiado();
            if (flechas.stream().anyMatch(f -> f.origen() == f.destino())) throw new ErrorUso("Una flecha tiene que unir dos objetivos distintos");
            for (long id : validos) {
                base.ejecutar("DELETE FROM mapa_posicion WHERE objetivo = ?", id);
                base.ejecutar("DELETE FROM mapa_flecha WHERE origen = ?", id);
            }
            posiciones.forEach(p -> base.ejecutar("INSERT OR REPLACE INTO mapa_posicion (objetivo, x, y) VALUES (?, ?, ?)", p.objetivo(), p.x(), p.y()));
            flechas.forEach(f -> base.ejecutar("INSERT OR IGNORE INTO mapa_flecha (origen, destino) VALUES (?, ?)", f.origen(), f.destino()));
            return null;
        });
    }

    private List<Opcion> perspectivas(long vision) {
        return base.consultar("SELECT id, nombre FROM perspectiva WHERE vision = ? ORDER BY id", r -> new Opcion(r.getLong(1), r.getString(2)), vision);
    }

    private List<Objetivo> objetivos(long vision) {
        return base.consultar("""
                SELECT o.id, o.nombre, p.nombre, m.x, m.y FROM objetivo o JOIN perspectiva p ON p.id = o.perspectiva
                LEFT JOIN mapa_posicion m ON m.objetivo = o.id WHERE p.vision = ? ORDER BY p.id, o.id""",
                r -> new Objetivo(r.getLong(1), r.getString(2), r.getString(3), (Integer) r.getObject(4), (Integer) r.getObject(5)), vision);
    }

    private static ErrorUso cambiado() {
        return new ErrorUso("La estructura ha cambiado mientras la editabas. Vuelve a abrirla");
    }
}
