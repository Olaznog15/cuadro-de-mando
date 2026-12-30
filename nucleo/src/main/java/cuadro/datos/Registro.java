package cuadro.datos;

import java.time.Clock;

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

    /** Hace un cambio y lo anota, o no hace ninguna de las dos cosas. */
    public void cambiar(String cuenta, String accion, Object detalle, Runnable cambio) {
        base.transaccion(() -> {
            cambio.run();
            anotar(cuenta, accion, detalle.toString());
            return null;
        });
    }
}
