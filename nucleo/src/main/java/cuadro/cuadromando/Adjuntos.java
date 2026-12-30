package cuadro.cuadromando;

import cuadro.datos.Base;
import cuadro.util.ErrorUso;
import java.util.List;

/** Archivos que acompañan a una ficha, KPI o PLANTILLA. Se guardan en la base de datos para que una copia de seguridad los incluya. */
public final class Adjuntos {
    public record Adjunto(long id, long ficha, String nombre) {}

    public record Contenido(String nombre, byte[] bytes) {}

    private final Base base;
    private final String tabla;
    private final String ficha;

    public Adjuntos(Base base, Ficha ficha) {
        this.base = base;
        this.ficha = ficha.tabla();
        this.tabla = ficha == Ficha.KPI ? "adjunto" : this.ficha + "_archivo";
    }

    public List<Adjunto> listar() {
        return base.consultar("SELECT id, " + ficha + ", nombre FROM " + tabla + " ORDER BY id", r -> new Adjunto(r.getLong(1), r.getLong(2), r.getString(3)));
    }

    public void guardar(long id, String nombre, byte[] contenido) {
        if (contenido.length == 0) throw new ErrorUso("El archivo está vacío");
        if (base.ejecutar("INSERT OR REPLACE INTO %1$s (%2$s, nombre, contenido) SELECT id, ?, ? FROM %2$s WHERE id = ?".formatted(tabla, ficha), nombre, contenido, id) == 0)
            throw Fichas.noExiste();
    }

    public Contenido leer(long id) {
        return base.consultar("SELECT nombre, contenido FROM " + tabla + " WHERE id = ?", r -> new Contenido(r.getString(1), r.getBytes(2)), id)
                .stream().findFirst().orElseThrow(() -> new ErrorUso("Ese archivo ya no existe"));
    }

    public void borrar(long id) {
        if (base.ejecutar("DELETE FROM " + tabla + " WHERE id = ?", id) == 0) throw new ErrorUso("Ese archivo ya no existe");
    }
}
