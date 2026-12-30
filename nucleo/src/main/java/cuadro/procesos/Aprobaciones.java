package cuadro.procesos;

import cuadro.datos.Base;
import cuadro.procesos.Motor.Paso;
import cuadro.seguridad.Permiso;
import cuadro.seguridad.Usuarios.Usuario;
import cuadro.util.ErrorUso;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** Quién puede responder cada paso, y qué se respondió. Por dónde va cada proceso lo sabe el motor. */
public final class Aprobaciones {
    /** @param puede si la cuenta que pregunta puede responderlo */
    public record Pendiente(String id, Tramite tramite, long elemento, String nombre, boolean puede) {}

    public record Respuesta(String paso, boolean aprobado, String motivo, String cuenta, long instante) {}

    /** @param seguir si, al terminar aprobado, se pide además preparar el siguiente */
    public record Decision(boolean aprobado, String motivo, boolean seguir) {}

    private record Autorizado(String proceso, String paso, long rol) {}

    private final Base base;
    private final Motor motor;
    private final Clock reloj;

    public Aprobaciones(Base base, Motor motor, Clock reloj) {
        this.base = base;
        this.motor = motor;
        this.reloj = reloj;
    }

    public List<Pendiente> pendientes(Usuario usuario) {
        List<Autorizado> autorizados = autorizados();
        return motor.pendientes().stream().flatMap(p -> Stream.of(Tramite.values()).filter(t -> t.proceso.equals(p.proceso()))
                .map(t -> new Pendiente(p.id(), t, Long.parseLong(p.elemento()), p.nombre(), puede(usuario, p, autorizados)))).toList();
    }

    public List<Pendiente> pendientes(Tramite tramite, long elemento, Usuario usuario) {
        return pendientes(usuario).stream().filter(p -> p.tramite() == tramite && p.elemento() == elemento).toList();
    }

    public List<Respuesta> respuestas(Tramite tramite, long elemento) {
        return base.consultar("SELECT paso, aprobado, motivo, cuenta, instante FROM aprobacion WHERE tramite = ? AND elemento = ? ORDER BY id",
                r -> new Respuesta(r.getString(1), r.getBoolean(2), r.getString(3), r.getString(4), r.getLong(5)), tramite, elemento);
    }

    public void iniciar(Tramite tramite, long elemento, Usuario usuario) {
        motor.pendientes(); // arranca el motor antes de ocupar la base de datos
        base.transaccion(() -> {
            comprobarParado(tramite, elemento);
            motor.iniciar(tramite.proceso, String.valueOf(elemento), datos(tramite, elemento, "*", new Decision(true, "", false), usuario));
            return null;
        });
    }

    /** @param alTerminar recibe si se aprobó, cuando ya no quedan pasos */
    public void responder(Tramite tramite, long elemento, String paso, Decision decision, Usuario usuario, Consumer<Boolean> alTerminar) {
        motor.pendientes();
        base.transaccion(() -> {
            Pendiente p = pendientes(tramite, elemento, usuario).stream().filter(x -> x.id().equals(paso)).findFirst()
                    .orElseThrow(() -> new ErrorUso("Ese paso ya se ha respondido"));
            if (!p.puede()) throw new ErrorUso("Tu cuenta no puede responder este paso");
            if (!decision.aprobado() && decision.motivo().isBlank()) throw new ErrorUso("Explica el motivo del rechazo");
            base.ejecutar("INSERT INTO aprobacion (tramite, elemento, paso, aprobado, motivo, cuenta, instante) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    tramite, elemento, p.nombre(), decision.aprobado() ? 1 : 0, decision.motivo(), usuario.cuenta(), reloj.instant().getEpochSecond());
            motor.completar(paso, datos(tramite, elemento, p.nombre().substring(0, 1), decision, usuario));
            if (pendientes(tramite, elemento, usuario).isEmpty()) alTerminar.accept(decision.aprobado());
            return null;
        });
    }

    /** Deja el trámite como antes de solicitarlo. Las respuestas dadas se conservan. */
    public void anular(Tramite tramite, long elemento) {
        motor.anular(tramite.proceso, String.valueOf(elemento));
    }

    /** Imagen PNG del proceso, con el paso pendiente marcado. */
    public byte[] dibujo(Tramite tramite, long elemento) {
        return motor.diagrama(tramite.proceso, String.valueOf(elemento));
    }

    public void comprobarParado(Tramite tramite, long elemento) {
        if (motor.pendientes().stream().anyMatch(p -> p.proceso().equals(tramite.proceso) && p.elemento().equals(String.valueOf(elemento))))
            throw new ErrorUso("Está pendiente de aprobación. Anula la solicitud primero");
    }

    public void olvidar(Tramite tramite, long elemento) {
        base.ejecutar("DELETE FROM aprobacion WHERE tramite = ? AND elemento = ?", tramite, elemento);
    }

    public List<Long> roles(String proceso, String paso) {
        return base.consultar("SELECT rol FROM proceso_rol WHERE proceso = ? AND paso = ? ORDER BY rol", r -> r.getLong(1), proceso, paso);
    }

    /** Sustituye los roles que pueden responder el paso. */
    public void ponerRoles(String proceso, String paso, Collection<Long> roles) {
        if (motor.procesos().stream().noneMatch(p -> p.clave().equals(proceso) && p.pasos().contains(paso))) throw new ErrorUso("No existe ese paso");
        base.transaccion(() -> {
            base.ejecutar("DELETE FROM proceso_rol WHERE proceso = ? AND paso = ?", proceso, paso);
            for (long rol : Set.copyOf(roles)) {
                if (base.ejecutar("INSERT INTO proceso_rol (proceso, paso, rol) SELECT ?, ?, id FROM rol WHERE id = ?", proceso, paso, rol) == 0)
                    throw new ErrorUso("No existe ese rol");
            }
            return null;
        });
    }

    private List<Autorizado> autorizados() {
        return base.consultar("SELECT proceso, paso, rol FROM proceso_rol", r -> new Autorizado(r.getString(1), r.getString(2), r.getLong(3)));
    }

    private static boolean puede(Usuario usuario, Paso paso, List<Autorizado> autorizados) {
        return usuario.permisos().contains(Permiso.ADMINISTRAR) || autorizados.stream().anyMatch(a ->
                a.proceso().equals(paso.proceso()) && a.paso().equals(paso.nombre()) && usuario.roles().contains(a.rol()));
    }

    private Map<String, Object> datos(Tramite tramite, long elemento, String tipo, Decision decision, Usuario usuario) {
        return Map.of(tramite.dato, String.valueOf(elemento), "confirm", decision.aprobado() ? "Y" : "N", "reason", decision.motivo(),
                "cuserid", usuario.cuenta(), "pdcaType", tipo, "new_child", decision.seguir() ? "Y" : "N", "date", LocalDate.now(reloj).toString());
    }
}
