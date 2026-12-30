package cuadro.datos;

import java.time.Clock;
import java.util.List;

/** Deja constancia de quién hizo qué. */
public final class Registro {
    private final Base base;
    private final Clock reloj;

    public Registro(Base base, Clock reloj) {
        this.base = base;
        this.reloj = reloj;
    }

    public void anotar(String cuenta, String accion, String detalle) {
        base.ejecutar("INSERT INTO registro (instante, cuenta, accion, detalle) VALUES (?, ?, ?, ?)",
                reloj.instant().getEpochSecond(), cuenta, accion, detalle);
    }

    public record Apunte(long id, long instante, String cuenta, String accion, String detalle) {}

    /**
     * Los más recientes primero, de cien en cien.
     *
     * @param buscado parte de la cuenta, la acción o el detalle; vacío para todos
     * @param antesDe el último que ya se ha visto, o null para empezar
     */
    public List<Apunte> listar(String buscado, Long antesDe) {
        return base.consultar("""
                SELECT id, instante, cuenta, accion, detalle FROM registro
                WHERE id < ifnull(?1, 9e18) AND (instr(lower(cuenta), lower(?2)) OR instr(lower(accion), lower(?2)) OR instr(lower(detalle), lower(?2)))
                ORDER BY id DESC LIMIT 100""",
                r -> new Apunte(r.getLong(1), r.getLong(2), r.getString(3), r.getString(4), r.getString(5)), antesDe, buscado);
    }

    /** Hace un cambio y lo anota, o no hace ninguna de las dos cosas. */
    public void cambiar(String cuenta, String accion, Object detalle, Runnable cambio) {
        base.transaccion(() -> {
            cambio.run();
            anotar(cuenta, accion, detalle.toString());
            return null;
        });
    }
}
