package cuadro.seguridad;

import cuadro.datos.Base;
import cuadro.seguridad.Usuarios.Usuario;
import cuadro.util.ErrorUso;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/** Claves de acceso para otros programas. Cada una actúa como una cuenta, con sus permisos. */
public final class Llaves {
    /** @param usada null si todavía no se ha usado */
    public record Llave(long id, String nombre, String cuenta, long creada, Long usada) {}

    private static final SecureRandom AZAR = new SecureRandom();
    private static final int BYTES = 32;

    private final Base base;
    private final Usuarios usuarios;
    private final Clock reloj;

    public Llaves(Base base, Usuarios usuarios, Clock reloj) {
        this.base = base;
        this.usuarios = usuarios;
        this.reloj = reloj;
    }

    public List<Llave> listar() {
        return base.consultar("SELECT l.id, l.nombre, u.cuenta, l.creada, l.usada FROM llave l JOIN usuario u ON u.id = l.usuario ORDER BY l.id",
                r -> new Llave(r.getLong(1), r.getString(2), r.getString(3), r.getLong(4), r.getObject(5) == null ? null : r.getLong(5)));
    }

    /** @return la clave, que no se puede volver a ver */
    public String crear(String nombre, long usuario) {
        if (nombre.isBlank()) throw new ErrorUso("Falta el nombre");
        if (usuarios.buscar(usuario).isEmpty()) throw new ErrorUso("No existe ese usuario");
        byte[] azar = new byte[BYTES];
        AZAR.nextBytes(azar);
        String clave = Base64.getUrlEncoder().withoutPadding().encodeToString(azar);
        base.ejecutar("INSERT INTO llave (nombre, usuario, resumen, creada) VALUES (?, ?, ?, ?)", nombre, usuario, resumir(clave), ahora());
        return clave;
    }

    public void borrar(long id) {
        base.ejecutar("DELETE FROM llave WHERE id = ?", id);
    }

    /** La cuenta a la que pertenece una clave, si está activa. */
    public Optional<Usuario> usuario(String clave) {
        String resumen = resumir(clave);
        Optional<Usuario> usuario = base.consultar("SELECT usuario FROM llave WHERE resumen = ?", r -> r.getLong(1), resumen)
                .stream().findFirst().flatMap(usuarios::buscar).filter(Usuario::activo);
        // Basta con saber el minuto; así no se escribe en cada petición.
        if (usuario.isPresent()) base.ejecutar("UPDATE llave SET usada = ? WHERE resumen = ? AND ifnull(usada, 0) < ?", ahora(), resumen, ahora() - 60);
        return usuario;
    }

    private long ahora() {
        return reloj.instant().getEpochSecond();
    }

    /** Un resumen sencillo basta porque la clave es larga y al azar, así que no se puede adivinar probando. */
    private static String resumir(String clave) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(clave.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
