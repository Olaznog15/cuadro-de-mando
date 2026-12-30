package cuadro.cuadromando;

import cuadro.datos.Base;
import cuadro.util.ErrorUso;
import java.util.List;

/** Archivos que acompañan a un KPI. Se guardan en la base de datos para que una copia de seguridad los incluya. */
public final class Adjuntos {
    public record Adjunto(long id, long kpi, String nombre) {}

    public record Contenido(String nombre, byte[] bytes) {}

    private final Base base;

    public Adjuntos(Base base) {
        this.base = base;
    }

    public List<Adjunto> listar() {
        return base.consultar("SELECT id, kpi, nombre FROM adjunto ORDER BY id", r -> new Adjunto(r.getLong(1), r.getLong(2), r.getString(3)));
    }

    public void guardar(long kpi, String nombre, byte[] contenido) {
        if (contenido.length == 0) throw new ErrorUso("El archivo está vacío");
        if (base.ejecutar("INSERT INTO adjunto (kpi, nombre, contenido) SELECT id, ?, ? FROM kpi WHERE id = ?", nombre, contenido, kpi) == 0)
            throw new ErrorUso("No existe ese KPI");
    }

    public Contenido leer(long id) {
        return base.consultar("SELECT nombre, contenido FROM adjunto WHERE id = ?", r -> new Contenido(r.getString(1), r.getBytes(2)), id)
                .stream().findFirst().orElseThrow(() -> new ErrorUso("Ese archivo ya no existe"));
    }

    public void borrar(long id) {
        if (base.ejecutar("DELETE FROM adjunto WHERE id = ?", id) == 0) throw new ErrorUso("Ese archivo ya no existe");
    }
}
