package cuadro.cuadromando;

import cuadro.datos.Base;
import cuadro.util.ErrorUso;
import java.util.List;

/** Espacios de trabajo: páginas que cada organización compone con los gráficos que le interesan. */
public final class Espacios {
    /** Lo que se puede poner. Los cuatro primeros salen de la visión elegida. */
    public enum Tipo { TARTA_PESOS, BARRAS_PERSPECTIVAS, LINEAS_FECHAS, TABLA_KPI, CONSULTA, WEB, INCRUSTADO }

    /**
     * @param ancho 1 para media página y 2 para la página entera
     * @param direccion la de la página, o el código que se incrusta
     */
    public record Panel(Tipo tipo, String titulo, int ancho, Long consulta, String direccion) {}

    public record Espacio(Long id, String nombre, String descripcion, List<Panel> paneles) {}

    private static final int PANELES_MAXIMOS = 20;

    private final Base base;

    public Espacios(Base base) {
        this.base = base;
    }

    public List<Espacio> listar() {
        return base.transaccion(() -> base.consultar("SELECT id, nombre, descripcion FROM espacio ORDER BY nombre",
                r -> new Espacio(r.getLong(1), r.getString(2), r.getString(3), paneles(r.getLong(1)))));
    }

    public long guardar(Espacio e) {
        if (e.nombre().isBlank()) throw new ErrorUso("Falta el nombre");
        if (e.paneles().isEmpty() || e.paneles().size() > PANELES_MAXIMOS) throw new ErrorUso("Un espacio tiene entre 1 y " + PANELES_MAXIMOS + " paneles");
        for (Panel p : e.paneles()) {
            if (p.tipo() == Tipo.CONSULTA && p.consulta() == null) throw new ErrorUso("Elige la consulta del panel");
            if (p.tipo() == Tipo.WEB && !p.direccion().matches("https://[^\\s/]+(/\\S*)?")) throw new ErrorUso("La dirección de la página tiene que empezar por https://");
            if (p.tipo() == Tipo.INCRUSTADO && p.direccion().isBlank()) throw new ErrorUso("Falta el código del panel");
        }
        return base.transaccion(() -> {
            if (!base.consultar("SELECT 1 FROM espacio WHERE nombre = ? AND id IS NOT ?", _ -> true, e.nombre(), e.id()).isEmpty())
                throw new ErrorUso("Ya existe ese nombre");
            long id = guardarFila(e);
            base.ejecutar("DELETE FROM espacio_panel WHERE espacio = ?", id);
            for (int i = 0; i < e.paneles().size(); i++) {
                Panel p = e.paneles().get(i);
                base.ejecutar("INSERT INTO espacio_panel (espacio, posicion, tipo, titulo, ancho, consulta, direccion) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        id, i, p.tipo(), p.titulo(), p.ancho(), p.tipo() == Tipo.CONSULTA ? p.consulta() : null, List.of(Tipo.WEB, Tipo.INCRUSTADO).contains(p.tipo()) ? p.direccion() : "");
            }
            return id;
        });
    }

    /** El código de un panel incrustado, que se enseña aparte del resto de la página. */
    public String incrustado(long espacio, int posicion) {
        return base.consultar("SELECT direccion FROM espacio_panel WHERE espacio = ? AND posicion = ? AND tipo = ?", r -> r.getString(1),
                espacio, posicion, Tipo.INCRUSTADO).stream().findFirst().orElseThrow(() -> new ErrorUso("Ese panel ya no existe"));
    }

    public void borrar(long id) {
        base.ejecutar("DELETE FROM espacio WHERE id = ?", id);
    }

    private long guardarFila(Espacio e) {
        if (e.id() == null) {
            base.ejecutar("INSERT INTO espacio (nombre, descripcion) VALUES (?, ?)", e.nombre(), e.descripcion());
            return base.consultar("SELECT last_insert_rowid()", r -> r.getLong(1)).getFirst();
        }
        if (base.ejecutar("UPDATE espacio SET nombre = ?, descripcion = ? WHERE id = ?", e.nombre(), e.descripcion(), e.id()) == 0)
            throw new ErrorUso("Ese espacio ya no existe");
        return e.id();
    }

    private List<Panel> paneles(long espacio) {
        return base.consultar("SELECT tipo, titulo, ancho, consulta, direccion FROM espacio_panel WHERE espacio = ? ORDER BY posicion",
                r -> new Panel(Tipo.valueOf(r.getString(1)), r.getString(2), r.getInt(3), r.getObject(4) == null ? null : r.getLong(4), r.getString(5)), espacio);
    }
}
