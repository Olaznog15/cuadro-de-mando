package cuadro.seguridad;

import cuadro.datos.Base;
import cuadro.util.ErrorUso;
import java.time.Clock;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/** Cuentas, roles e inicio de sesión. */
public final class Usuarios {
    /**
     * @param sesion cambia al modificar la clave o desactivar la cuenta, y cierra las sesiones abiertas
     * @param directorio si su contraseña es la del directorio de la empresa
     */
    public record Usuario(long id, String cuenta, String nombre, boolean activo, int sesion, Set<Permiso> permisos,
            List<Long> roles, Long empleado, boolean directorio) {}

    /** @param departamentos junto con empleados, lo único que puede consultar; si los dos están vacíos, no hay límite */
    public record Rol(long id, String nombre, Set<Permiso> permisos, List<Long> departamentos, List<Long> empleados) {}

    public static final long ROL_ADMINISTRACION = 1;
    private static final String CUENTA = "[\\p{L}\\p{N}._@-]{2,50}";
    private static final int CLAVE_MINIMA = 10;
    private static final int CLAVE_MAXIMA = 200;
    private static final int FALLOS_MAXIMOS = 5;
    private static final long SEGUNDOS_BLOQUEO = 15 * 60;
    /** Se comprueba cuando la cuenta no existe, para que la respuesta tarde lo mismo. */
    private static final String CLAVE_FALSA = Claves.proteger("cuenta inexistente");

    private final Base base;
    private final Clock reloj;
    private final Directorio directorio;

    public Usuarios(Base base, Clock reloj) {
        this.base = base;
        this.reloj = reloj;
        this.directorio = new Directorio(base);
    }

    /** El de la empresa, por si no se quieren contraseñas propias de la aplicación. */
    public Directorio directorio() {
        return directorio;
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
        if (!cuenta.matches(CUENTA))
            throw new ErrorUso("La cuenta necesita entre 2 y 50 letras o números, sin espacios");
        if (nombre.isBlank()) throw new ErrorUso("Falta el nombre");
        validarClave(clave);
        String protegida = Claves.proteger(clave);
        return base.transaccion(() -> {
            if (!base.consultar("SELECT 1 FROM usuario WHERE cuenta = ?", _ -> true, cuenta).isEmpty())
                throw new ErrorUso("Ya existe esa cuenta");
            base.ejecutar("INSERT INTO usuario (cuenta, nombre, clave) VALUES (?, ?, ?)", cuenta, nombre.strip(), protegida);
            long id = base.consultar("SELECT last_insert_rowid()", r -> r.getLong(1)).getFirst();
            ponerRoles(id, roles);
            return buscar(id).orElseThrow();
        });
    }

    /** @return vacío si la cuenta o la clave no son correctas, o si la cuenta está bloqueada */
    public Optional<Usuario> entrar(String cuenta, String clave) {
        record Acceso(long id, String clave, boolean activo, long bloqueadoHasta, boolean directorio) {}
        var acceso = base.consultar("SELECT id, clave, activo, bloqueado_hasta, directorio FROM usuario WHERE cuenta = ?",
                r -> new Acceso(r.getLong(1), r.getString(2), r.getBoolean(3), r.getLong(4), r.getBoolean(5)), cuenta)
                .stream().findFirst();
        long ahora = reloj.instant().getEpochSecond();
        boolean permitida = acceso.isEmpty() || acceso.get().activo() && acceso.get().bloqueadoHasta() <= ahora;
        Optional<Directorio.Conexion> empresa = directorio.conexion().filter(Directorio.Conexion::activo);
        if (permitida && empresa.isPresent() && cuenta.matches(CUENTA) && clave.length() <= CLAVE_MAXIMA
                && acceso.map(Acceso::directorio).orElse(empresa.get().rol() != null)) {
            Optional<String> nombre = directorio.entrar(empresa.get(), cuenta, clave);
            if (acceso.isEmpty()) return nombre.map(n -> crearDelDirectorio(cuenta, n, empresa.get().rol()));
            return anotarIntento(acceso.get().id(), nombre.isPresent(), ahora);
        }
        boolean correcta = clave.length() <= CLAVE_MAXIMA
                && Claves.coincide(clave, acceso.map(Acceso::clave).orElse(CLAVE_FALSA));
        if (acceso.isEmpty() || !permitida) return Optional.empty();
        return anotarIntento(acceso.get().id(), correcta && !acceso.get().directorio(), ahora);
    }

    private Optional<Usuario> anotarIntento(long id, boolean correcto, long ahora) {
        if (correcto) {
            base.ejecutar("UPDATE usuario SET fallos = 0, bloqueado_hasta = 0 WHERE id = ?", id);
            return buscar(id);
        }
        base.ejecutar("""
                UPDATE usuario SET
                  bloqueado_hasta = CASE WHEN fallos + 1 >= ? THEN ? ELSE 0 END,
                  fallos = CASE WHEN fallos + 1 >= ? THEN 0 ELSE fallos + 1 END
                WHERE id = ?""", FALLOS_MAXIMOS, ahora + SEGUNDOS_BLOQUEO, FALLOS_MAXIMOS, id);
        return Optional.empty();
    }

    /** Su contraseña de aquí es al azar y no la sabe nadie; la que cuenta es la del directorio. */
    private Usuario crearDelDirectorio(String cuenta, String nombre, long rol) {
        return base.transaccion(() -> {
            long id = crear(cuenta, nombre, UUID.randomUUID().toString(), List.of(rol)).id();
            base.ejecutar("UPDATE usuario SET directorio = 1 WHERE id = ?", id);
            return buscar(id).orElseThrow();
        });
    }

    /** Prueba la conexión guardada, aunque no esté activa. @return el nombre de la persona */
    public String probarDirectorio(String cuenta, String clave) {
        Directorio.Conexion c = directorio.conexion().orElseThrow(() -> new ErrorUso("Guarda antes los datos del directorio"));
        if (!cuenta.matches(CUENTA)) throw new ErrorUso("La cuenta necesita entre 2 y 50 letras o números, sin espacios");
        return directorio.entrar(c, cuenta, clave).orElseThrow(() -> new ErrorUso("El directorio responde, pero esa cuenta o esa contraseña no son correctas"));
    }

    public void cambiarClave(long id, String actual, String nueva) {
        if (buscar(id).orElseThrow().directorio()) throw new ErrorUso("Tu contraseña es la de la empresa y no se cambia aquí");
        String guardada = base.consultar("SELECT clave FROM usuario WHERE id = ?", r -> r.getString(1), id).getFirst();
        if (actual.length() > CLAVE_MAXIMA || !Claves.coincide(actual, guardada))
            throw new ErrorUso("La contraseña actual no es correcta");
        validarClave(nueva);
        base.ejecutar("UPDATE usuario SET clave = ?, sesion = sesion + 1 WHERE id = ?", Claves.proteger(nueva), id);
    }

    /** La pone quien administra, por ejemplo porque se ha olvidado. */
    public void ponerClave(long id, String nueva) {
        validarClave(nueva);
        base.ejecutar("UPDATE usuario SET clave = ?, sesion = sesion + 1, fallos = 0, bloqueado_hasta = 0 WHERE id = ?", Claves.proteger(nueva), id);
    }

    public void activar(long id, boolean activo) {
        base.transaccion(() -> {
            if (base.ejecutar("UPDATE usuario SET activo = ?, sesion = sesion + 1 WHERE id = ?", activo ? 1 : 0, id) == 0)
                throw new ErrorUso("No existe ese usuario");
            comprobarAdministracion();
            return null;
        });
    }

    /**
     * @param empleado ficha de esa persona, o null
     * @param directorio si entra con la contraseña de la empresa
     */
    public void editar(long id, String nombre, Collection<Long> roles, Long empleado, boolean directorio) {
        if (nombre.isBlank()) throw new ErrorUso("Falta el nombre");
        base.transaccion(() -> {
            if (base.ejecutar("UPDATE usuario SET nombre = ?, directorio = ? WHERE id = ?", nombre.strip(), directorio ? 1 : 0, id) == 0) throw new ErrorUso("No existe ese usuario");
            base.ejecutar("DELETE FROM usuario_rol WHERE usuario = ?", id);
            ponerRoles(id, roles);
            comprobarAdministracion();
            base.ejecutar("UPDATE empleado SET usuario = NULL WHERE usuario = ?", id);
            if (empleado != null && base.ejecutar("UPDATE empleado SET usuario = ? WHERE id = ? AND usuario IS NULL", id, empleado) == 0)
                throw new ErrorUso("Ese empleado no existe o ya tiene otra cuenta");
            return null;
        });
    }

    /** @param id null para crear un rol nuevo */
    public long guardarRol(Long id, String nombre, Collection<Permiso> permisos, Collection<Long> departamentos, Collection<Long> empleados) {
        if (id != null && id == ROL_ADMINISTRACION) throw new ErrorUso("El rol de administración no se puede cambiar");
        return base.transaccion(() -> {
            if (!base.consultar("SELECT 1 FROM rol WHERE nombre = ? AND id IS NOT ?", _ -> true, nombre.strip(), id).isEmpty())
                throw new ErrorUso("Ya existe un rol con ese nombre");
            if (id == null) base.ejecutar("INSERT INTO rol (nombre) VALUES (?)", nombre.strip());
            else if (base.ejecutar("UPDATE rol SET nombre = ? WHERE id = ?", nombre.strip(), id) == 0) throw new ErrorUso("No existe ese rol");
            long rol = id == null ? base.consultar("SELECT last_insert_rowid()", r -> r.getLong(1)).getFirst() : id;
            ponerLista(rol, "permiso", permisos);
            ponerLista(rol, "departamento", departamentos);
            ponerLista(rol, "empleado", empleados);
            return rol;
        });
    }

    public void borrarRol(long id) {
        if (id == ROL_ADMINISTRACION) throw new ErrorUso("El rol de administración no se puede cambiar");
        try {
            base.ejecutar("DELETE FROM rol WHERE id = ?", id);
        } catch (Base.ErrorDatos e) {
            if (e.enUso()) throw new ErrorUso("No se puede eliminar porque hay cuentas con ese rol");
            throw e;
        }
    }

    /** Quien tiene todos sus roles limitados ve lo que permiten entre todos, su ficha de empleado y sus departamentos. */
    public Vista vista(Usuario usuario) {
        List<Rol> suyos = roles().stream().filter(r -> usuario.roles().contains(r.id())).toList();
        if (usuario.permisos().contains(Permiso.ADMINISTRAR)
                || suyos.stream().anyMatch(r -> r.departamentos().isEmpty() && r.empleados().isEmpty())) return new Vista(true, Set.of(), Set.of());
        Set<Long> departamentos = new HashSet<>();
        Set<Long> empleados = new HashSet<>();
        suyos.forEach(r -> {
            departamentos.addAll(r.departamentos());
            empleados.addAll(r.empleados());
        });
        if (usuario.empleado() != null) {
            empleados.add(usuario.empleado());
            departamentos.addAll(base.consultar("SELECT departamento FROM empleado_departamento WHERE empleado = ?", r -> r.getLong(1), usuario.empleado()));
        }
        return new Vista(false, departamentos, empleados);
    }

    public Optional<Usuario> buscar(long id) {
        return leer("WHERE u.id = ?", id).stream().findFirst();
    }

    public List<Usuario> listar() {
        return leer("");
    }

    public List<Rol> roles() {
        return base.consultar("""
                SELECT id, nombre, (SELECT group_concat(permiso) FROM rol_permiso WHERE rol = r.id),
                  (SELECT group_concat(departamento) FROM rol_departamento WHERE rol = r.id),
                  (SELECT group_concat(empleado) FROM rol_empleado WHERE rol = r.id) FROM rol r ORDER BY id""",
                r -> new Rol(r.getLong(1), r.getString(2), permisos(r.getString(3)), ids(r.getString(4)), ids(r.getString(5))));
    }

    private List<Usuario> leer(String condicion, Object... valores) {
        return base.consultar("""
                SELECT u.id, u.cuenta, u.nombre, u.activo, u.sesion, group_concat(DISTINCT p.permiso),
                  group_concat(DISTINCT r.rol), (SELECT id FROM empleado WHERE usuario = u.id), u.directorio
                FROM usuario u
                LEFT JOIN usuario_rol r ON r.usuario = u.id
                LEFT JOIN rol_permiso p ON p.rol = r.rol
                %s GROUP BY u.id ORDER BY u.cuenta""".formatted(condicion),
                r -> new Usuario(r.getLong(1), r.getString(2), r.getString(3), r.getBoolean(4), r.getInt(5),
                        permisos(r.getString(6)), ids(r.getString(7)), r.getString(8) == null ? null : r.getLong(8), r.getBoolean(9)), valores);
    }

    private void ponerRoles(long usuario, Collection<Long> roles) {
        if (roles.isEmpty()) throw new ErrorUso("Elige al menos un rol");
        for (long rol : Set.copyOf(roles)) {
            if (base.ejecutar("INSERT INTO usuario_rol (usuario, rol) SELECT ?, id FROM rol WHERE id = ?", usuario, rol) == 0)
                throw new ErrorUso("No existe ese rol");
        }
    }

    private void ponerLista(long rol, String columna, Collection<?> valores) {
        base.ejecutar("DELETE FROM rol_" + columna + " WHERE rol = ?", rol);
        for (Object v : Set.copyOf(valores)) base.ejecutar("INSERT INTO rol_%1$s (rol, %1$s) VALUES (?, ?)".formatted(columna), rol, v);
    }

    private void comprobarAdministracion() {
        if (listar().stream().noneMatch(u -> u.activo() && u.permisos().contains(Permiso.ADMINISTRAR)))
            throw new ErrorUso("Tiene que quedar al menos una cuenta activa que pueda administrar");
        if (listar().stream().noneMatch(u -> u.activo() && !u.directorio() && u.permisos().contains(Permiso.ADMINISTRAR)))
            throw new ErrorUso("Tiene que quedar al menos una cuenta de administración con contraseña propia, por si falla el directorio");
    }

    private static List<Long> ids(String lista) {
        return lista == null ? List.of() : Stream.of(lista.split(",")).map(Long::valueOf).toList();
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
