package cuadro.avisos;

import cuadro.avisos.Cartero.Mensaje;
import cuadro.avisos.Cartero.Seguridad;
import cuadro.avisos.Cartero.Servidor;
import cuadro.cuadromando.Ajustes;
import cuadro.cuadromando.Ajustes.Ajuste;
import cuadro.datos.Base;
import cuadro.util.ErrorUso;
import cuadro.util.Textos;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** Cola de correos. Se guardan antes de enviarse, para no perderlos si falla la conexión o se cierra la aplicación. */
public final class Correo {
    public enum Estado { PENDIENTE, ENVIADO, FALLIDO }

    public record Envio(long id, long creado, String para, String asunto, Estado estado, String error) {}

    private static final int INTENTOS_MAXIMOS = 8;
    private static final Duration CONSERVAR = Duration.ofDays(30);
    private static final int ENVIOS_POR_VEZ = 20;
    private static final int ERROR_MAXIMO = 500;

    private final Base base;
    private final Cartero cartero;
    private final Clock reloj;

    public Correo(Base base, Cartero cartero, Clock reloj) {
        this.base = base;
        this.cartero = cartero;
        this.reloj = reloj;
    }

    /** Separa direcciones escritas con comas, puntos y comas o espacios. */
    public static List<String> direcciones(String texto) {
        List<String> lista = Stream.of(texto.strip().split("[\\s,;]+")).filter(d -> !d.isEmpty()).distinct().toList();
        for (String d : lista) if (!d.matches("[^@<>\"\\p{Cntrl}]+@[^@<>\"\\p{Cntrl}]+")) throw new ErrorUso("Dirección de correo no válida: " + d);
        return lista;
    }

    public Optional<Servidor> servidor() {
        return base.consultar("SELECT activo, servidor, puerto, seguridad, usuario, clave, remitente FROM servidor_correo",
                r -> new Servidor(r.getBoolean(1), r.getString(2), r.getInt(3), Seguridad.valueOf(r.getString(4)), r.getString(5), r.getString(6),
                        r.getString(7))).stream().findFirst();
    }

    public boolean activo() {
        return servidor().filter(Servidor::activo).isPresent();
    }

    /** Si la clave llega vacía, conserva la guardada, salvo que cambie el servidor o el usuario. */
    public void guardarServidor(Servidor s) {
        if (s.servidor().isBlank()) throw new ErrorUso("Falta el servidor");
        if (s.puerto() < 1 || s.puerto() > 65_535) throw new ErrorUso("El puerto tiene que estar entre 1 y 65535");
        if (direcciones(s.remitente()).size() != 1) throw new ErrorUso("Falta la dirección del remitente");
        String clave = !s.clave().isEmpty() || s.usuario().isEmpty() ? s.clave() : servidor()
                .filter(a -> a.servidor().equals(s.servidor()) && a.usuario().equals(s.usuario())).map(Servidor::clave)
                .orElseThrow(() -> new ErrorUso("Falta la contraseña del correo"));
        base.ejecutar("""
                INSERT OR REPLACE INTO servidor_correo (id, activo, servidor, puerto, seguridad, usuario, clave, remitente)
                VALUES (1, ?, ?, ?, ?, ?, ?, ?)""", s.activo() ? 1 : 0, s.servidor(), s.puerto(), s.seguridad(), s.usuario(), clave, s.remitente());
    }

    /** Envía ahora mismo, sin pasar por la cola, para ver si la configuración funciona. */
    public void probar(String para, Textos textos) {
        Servidor s = servidor().orElseThrow(() -> new ErrorUso("Guarda antes los datos del servidor"));
        List<String> direcciones = direcciones(para);
        if (direcciones.isEmpty()) throw new ErrorUso("Falta la dirección");
        try {
            cartero.enviar(s, new Mensaje(direcciones, textos.traducir("Correo de prueba"), "<p>" + Html.texto(textos.traducir("El correo funciona.")) + "</p>"));
        } catch (Exception e) {
            throw new ErrorUso("No se ha podido enviar. " + explicar(e));
        }
    }

    public void encolar(String para, String asunto, String html) {
        List<String> direcciones = direcciones(para);
        if (direcciones.isEmpty()) return;
        String diseno = new Ajustes(base).leer().get(Ajuste.PLANTILLA_CORREO);
        String completo = diseno.replace("${titulo}", Html.texto(asunto)).replace("${fecha}", LocalDate.now(reloj).toString()).replace("${mensaje}", html);
        base.ejecutar("INSERT INTO correo (creado, para, asunto, html) VALUES (?, ?, ?, ?)", ahora(), String.join(", ", direcciones), asunto, completo);
    }

    /** Encola un texto sin formato. */
    public void encolarTexto(String para, String asunto, String texto) {
        if (!activo()) throw new ErrorUso("El correo no está configurado o está desactivado");
        if (direcciones(para).isEmpty()) throw new ErrorUso("Falta la dirección");
        encolar(para, asunto, "<p>" + Html.texto(texto) + "</p>");
    }

    /** Envía lo que toque. Entre intento e intento espera cada vez el doble, desde un minuto. */
    public void enviarPendientes() {
        base.ejecutar("DELETE FROM correo WHERE estado <> 'PENDIENTE' AND creado < ?", ahora() - CONSERVAR.toSeconds());
        Servidor s = servidor().filter(Servidor::activo).orElse(null);
        if (s == null) return;
        record Pendiente(long id, String para, String asunto, String html, int intentos) {}
        for (Pendiente p : base.consultar("SELECT id, para, asunto, html, intentos FROM correo WHERE estado = 'PENDIENTE' AND siguiente <= ? ORDER BY id LIMIT ?",
                r -> new Pendiente(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getInt(5)), ahora(), ENVIOS_POR_VEZ)) {
            try {
                cartero.enviar(s, new Mensaje(direcciones(p.para()), p.asunto(), p.html()));
                base.ejecutar("UPDATE correo SET estado = 'ENVIADO', error = '' WHERE id = ?", p.id());
            } catch (Exception e) {
                int intentos = p.intentos() + 1;
                base.ejecutar("UPDATE correo SET estado = ?, intentos = ?, siguiente = ?, error = ? WHERE id = ?",
                        intentos >= INTENTOS_MAXIMOS ? Estado.FALLIDO : Estado.PENDIENTE, intentos, ahora() + (60L << p.intentos()), explicar(e), p.id());
            }
        }
    }

    /** Los últimos, para ver cómo han ido. */
    public List<Envio> listar() {
        return base.consultar("SELECT id, creado, para, asunto, estado, error FROM correo ORDER BY id DESC LIMIT 100", r -> new Envio(r.getLong(1),
                r.getLong(2), r.getString(3), r.getString(4), Estado.valueOf(r.getString(5)), r.getString(6)));
    }

    public void reintentar(long id) {
        base.ejecutar("UPDATE correo SET estado = 'PENDIENTE', intentos = 0, siguiente = 0 WHERE id = ? AND estado <> 'ENVIADO'", id);
    }

    public void borrar(long id) {
        base.ejecutar("DELETE FROM correo WHERE id = ?", id);
    }

    private long ahora() {
        return reloj.instant().getEpochSecond();
    }

    private static String explicar(Exception e) {
        String texto = e.getMessage() == null ? e.toString() : e.getMessage().strip();
        return texto.substring(0, Math.min(texto.length(), ERROR_MAXIMO));
    }
}
