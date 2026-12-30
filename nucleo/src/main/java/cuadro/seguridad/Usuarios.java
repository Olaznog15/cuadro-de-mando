package cuadro.seguridad;

import cuadro.datos.Base;
import cuadro.util.ErrorUso;
import java.time.Clock;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Cuentas, roles e inicio de sesión. */
public final class Usuarios {
    /** @param sesion cambia al modificar la clave o desactivar la cuenta, y cierra las sesiones abiertas */
    public record Usuario(long id, String cuenta, String nombre, boolean activo, int sesion, Set<Permiso> permisos) {}

    public record Rol(long id, String nombre) {}

    public static final long ROL_ADMINISTRACION = 1;
    private static final int CLAVE_MINIMA = 10;
    private static final int CLAVE_MAXIMA = 200;
    private static final int FALLOS_MAXIMOS = 5;
    private static final long SEGUNDOS_BLOQUEO = 15 * 60;
    /** Se comprueba cuando la cuenta no existe, para que la respuesta tarde lo mismo. */
    private static final String CLAVE_FALSA = Claves.proteger("cuenta inexistente");

    private final Base base;
    private final Clock reloj;

    public Usuarios(Base base, Clock reloj) {
        this.base = base;
        this.reloj = reloj;
    }

    public boolean hayUsuarios() {
        return !base.consultar("SELECT 1 FROM usuario LIMIT 1", _ -> true).isEmpty();
    }

    /** Crea la primera cuenta. Solo funciona si todavía no hay ninguna. */
    public Usuario crearPrimero(String cuenta, String nombre, String clave) {
        return base.transaccion(() -> {
            if (hayUsuarios()) throw new ErrorUso("La aplicación ya está configurada");
            return crear(cuenta, nombre, clave, List.of(ROL_ADMINISTRACION));
        });
    }

    public Usuario crear(String cuenta, String nombre, String clave, Collection<Long> roles) {
        if (!cuenta.matches("[\\p{L}\\p{N}._@-]{2,50}"))
            throw new ErrorUso("La cuenta necesita entre 2 y 50 letras o números, sin espacios");
        if (nombre.isBlank()) throw new ErrorUso("Falta el nombre");
        if (roles.isEmpty()) throw new ErrorUso("Elige al menos un rol");
        validarClave(clave);
        String protegida = Claves.proteger(clave);
        return base.transaccion(() -> {
            if (!base.consultar("SELECT 1 FROM usuario WHERE cuenta = ?", _ -> true, cuenta).isEmpty())
                throw new ErrorUso("Ya existe esa cuenta");
            base.ejecutar("INSERT INTO usuario (cuenta, nombre, clave) VALUES (?, ?, ?)", cuenta, nombre.strip(), protegida);
            long id = base.consultar("SELECT last_insert_rowid()", r -> r.getLong(1)).getFirst();
            for (long rol : Set.copyOf(roles)) {
                if (base.ejecutar("INSERT INTO usuario_rol (usuario, rol) SELECT ?, id FROM rol WHERE id = ?", id, rol) == 0)
                    throw new ErrorUso("No existe ese rol");
            }
            return buscar(id).orElseThrow();
        });
    }

    /** @return vacío si la cuenta o la clave no son correctas, o si la cuenta está bloqueada */
    public Optional<Usuario> entrar(String cuenta, String clave) {
        record Acceso(long id, String clave, boolean activo, long bloqueadoHasta) {}
        var acceso = base.consultar("SELECT id, clave, activo, bloqueado_hasta FROM usuario WHERE cuenta = ?",
                r -> new Acceso(r.getLong(1), r.getString(2), r.getBoolean(3), r.getLong(4)), cuenta)
                .stream().findFirst();
        boolean correcta = clave.length() <= CLAVE_MAXIMA
                && Claves.coincide(clave, acceso.map(Acceso::clave).orElse(CLAVE_FALSA));
        if (acceso.isEmpty()) return Optional.empty();
        Acceso a = acceso.get();
        long ahora = reloj.instant().getEpochSecond();
        if (!a.activo() || a.bloqueadoHasta() > ahora) return Optional.empty();
        if (!correcta) {
            base.ejecutar("""
                    UPDATE usuario SET
                      bloqueado_hasta = CASE WHEN fallos + 1 >= ? THEN ? ELSE 0 END,
                      fallos = CASE WHEN fallos + 1 >= ? THEN 0 ELSE fallos + 1 END
                    WHERE id = ?""", FALLOS_MAXIMOS, ahora + SEGUNDOS_BLOQUEO, FALLOS_MAXIMOS, a.id());
            return Optional.empty();
        }
        base.ejecutar("UPDATE usuario SET fallos = 0, bloqueado_hasta = 0 WHERE id = ?", a.id());
        return buscar(a.id());
    }

    public void cambiarClave(long id, String actual, String nueva) {
        String guardada = base.consultar("SELECT clave FROM usuario WHERE id = ?", r -> r.getString(1), id).getFirst();
        if (actual.length() > CLAVE_MAXIMA || !Claves.coincide(actual, guardada))
            throw new ErrorUso("La contraseña actual no es correcta");
        validarClave(nueva);
        base.ejecutar("UPDATE usuario SET clave = ?, sesion = sesion + 1 WHERE id = ?", Claves.proteger(nueva), id);
    }

    public void activar(long id, boolean activo) {
        base.transaccion(() -> {
            if (base.ejecutar("UPDATE usuario SET activo = ?, sesion = sesion + 1 WHERE id = ?", activo ? 1 : 0, id) == 0)
                throw new ErrorUso("No existe ese usuario");
            if (listar().stream().noneMatch(u -> u.activo() && u.permisos().contains(Permiso.ADMINISTRAR)))
                throw new ErrorUso("Tiene que quedar al menos una cuenta activa que pueda administrar");
            return null;
        });
    }

    public Optional<Usuario> buscar(long id) {
        return leer("WHERE u.id = ?", id).stream().findFirst();
    }

    public List<Usuario> listar() {
        return leer("");
    }

    public List<Rol> roles() {
        return base.consultar("SELECT id, nombre FROM rol ORDER BY id", r -> new Rol(r.getLong(1), r.getString(2)));
    }

    private List<Usuario> leer(String condicion, Object... valores) {
        return base.consultar("""
                SELECT u.id, u.cuenta, u.nombre, u.activo, u.sesion, group_concat(DISTINCT p.permiso)
                FROM usuario u
                LEFT JOIN usuario_rol r ON r.usuario = u.id
                LEFT JOIN rol_permiso p ON p.rol = r.rol
                %s GROUP BY u.id ORDER BY u.cuenta""".formatted(condicion),
                r -> new Usuario(r.getLong(1), r.getString(2), r.getString(3), r.getBoolean(4), r.getInt(5),
                        permisos(r.getString(6))), valores);
    }

    private static Set<Permiso> permisos(String lista) {
        Set<Permiso> permisos = EnumSet.noneOf(Permiso.class);
        if (lista != null) for (String p : lista.split(",")) permisos.add(Permiso.valueOf(p));
        return permisos;
    }

    private static void validarClave(String clave) {
        if (clave.length() < CLAVE_MINIMA || clave.length() > CLAVE_MAXIMA)
            throw new ErrorUso("La contraseña necesita entre " + CLAVE_MINIMA + " y " + CLAVE_MAXIMA + " caracteres");
    }
}
