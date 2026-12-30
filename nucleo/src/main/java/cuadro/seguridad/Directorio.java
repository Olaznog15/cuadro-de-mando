package cuadro.seguridad;

import cuadro.datos.Base;
import cuadro.util.ErrorUso;
import java.util.Hashtable;
import java.util.List;
import java.util.Optional;
import javax.naming.AuthenticationException;
import javax.naming.Context;
import javax.naming.NamingException;
import javax.naming.directory.InitialDirContext;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;

/** Comprueba cuentas y contraseñas en el directorio de la empresa, LDAP o Active Directory. */
public final class Directorio {
    /**
     * Con «cuenta» se busca a la persona en las bases y después se comprueba su contraseña. Sin ella se entra directamente.
     *
     * @param url ldap://servidor:389 o ldaps://servidor:636
     * @param bases dónde buscar, una por línea
     * @param filtro con {0} en el sitio de la cuenta
     * @param directa cómo se llama la persona para el servidor, con {0} en el sitio de la cuenta; solo si no hay «cuenta»
     * @param rol el que reciben las cuentas que se crean al entrar por primera vez, o null para no crearlas
     */
    public record Conexion(boolean activo, String url, String cuenta, String clave, String bases, String filtro, String directa, Long rol) {}

    private static final String HUECO = "{0}";
    private static final String MILISEGUNDOS = "8000";
    private static final List<String> NOMBRES = List.of("displayName", "cn");

    private final Base base;

    public Directorio(Base base) {
        this.base = base;
    }

    public Optional<Conexion> conexion() {
        return base.consultar("SELECT activo, url, cuenta, clave, bases, filtro, directa, rol FROM directorio",
                r -> new Conexion(r.getBoolean(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6), r.getString(7),
                        r.getObject(8) == null ? null : r.getLong(8))).stream().findFirst();
    }

    /** Si la clave llega vacía, conserva la guardada, salvo que cambie el servidor o la cuenta. */
    public void guardar(Conexion c) {
        if (!c.url().matches("ldaps?://[^\\s/]+/?")) throw new ErrorUso("La dirección tiene que ser como ldaps://servidor:636");
        if (c.cuenta().isEmpty() && !c.directa().contains(HUECO)) throw new ErrorUso("Escribe la cuenta que busca o la forma de entrar, con {0} en el sitio de la cuenta");
        if (!c.cuenta().isEmpty() && (c.bases().isBlank() || !c.filtro().contains(HUECO))) throw new ErrorUso("Escribe dónde se busca y el filtro, con {0} en el sitio de la cuenta");
        String clave = !c.clave().isEmpty() || c.cuenta().isEmpty() ? c.clave() : conexion()
                .filter(a -> a.url().equals(c.url()) && a.cuenta().equals(c.cuenta())).map(Conexion::clave)
                .orElseThrow(() -> new ErrorUso("Falta la contraseña de la cuenta que busca"));
        base.ejecutar("INSERT OR REPLACE INTO directorio (id, activo, url, cuenta, clave, bases, filtro, directa, rol) VALUES (1, ?, ?, ?, ?, ?, ?, ?, ?)",
                c.activo() ? 1 : 0, c.url(), c.cuenta(), clave, c.bases(), c.filtro(), c.directa(), c.rol());
    }

    /**
     * @param cuenta ya comprobada: letras, números, punto, guion, guion bajo y arroba
     * @return el nombre de la persona, o vacío si la cuenta o la clave no son correctas
     */
    Optional<String> entrar(Conexion c, String cuenta, String clave) {
        if (clave.isEmpty()) return Optional.empty(); // muchos servidores dan por buena una clave vacía
        try {
            if (c.cuenta().isEmpty()) return acepta(c, c.directa().replace(HUECO, cuenta), clave) ? Optional.of(cuenta) : Optional.empty();
            Persona p = buscar(c, cuenta);
            return p != null && acepta(c, p.ruta(), clave) ? Optional.of(p.nombre()) : Optional.empty();
        } catch (NamingException e) {
            throw new ErrorUso("El directorio de la empresa no responde. " + explicar(e));
        }
    }

    private record Persona(String ruta, String nombre) {}

    private static Persona buscar(Conexion c, String cuenta) throws NamingException {
        InitialDirContext directorio = abrir(c.url(), c.cuenta(), c.clave());
        try {
            SearchControls como = new SearchControls();
            como.setSearchScope(SearchControls.SUBTREE_SCOPE);
            como.setReturningAttributes(NOMBRES.toArray(String[]::new));
            como.setCountLimit(1);
            for (String donde : c.bases().lines().map(String::strip).filter(b -> !b.isEmpty()).toList()) {
                var encontradas = directorio.search(donde, c.filtro(), new Object[] {cuenta}, como);
                if (encontradas.hasMore()) {
                    SearchResult r = encontradas.next();
                    return new Persona(r.getNameInNamespace(), nombre(r, cuenta));
                }
            }
            return null;
        } finally {
            directorio.close();
        }
    }

    private static String nombre(SearchResult r, String cuenta) throws NamingException {
        for (String n : NOMBRES) {
            var atributo = r.getAttributes().get(n);
            if (atributo != null && atributo.get() instanceof String s && !s.isBlank()) return s;
        }
        return cuenta;
    }

    private static boolean acepta(Conexion c, String quien, String clave) throws NamingException {
        try {
            abrir(c.url(), quien, clave).close();
            return true;
        } catch (AuthenticationException e) {
            return false;
        }
    }

    private static InitialDirContext abrir(String url, String quien, String clave) throws NamingException {
        Hashtable<String, String> datos = new Hashtable<>();
        datos.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.ldap.LdapCtxFactory");
        datos.put(Context.PROVIDER_URL, url);
        datos.put(Context.SECURITY_AUTHENTICATION, "simple");
        datos.put(Context.SECURITY_PRINCIPAL, quien);
        datos.put(Context.SECURITY_CREDENTIALS, clave);
        datos.put("com.sun.jndi.ldap.connect.timeout", MILISEGUNDOS);
        datos.put("com.sun.jndi.ldap.read.timeout", MILISEGUNDOS);
        return new InitialDirContext(datos);
    }

    private static String explicar(NamingException e) {
        return e.getMessage() == null ? e.toString() : e.getMessage().strip();
    }
}
