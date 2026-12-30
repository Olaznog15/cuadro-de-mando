package cuadro.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.datos.Base;
import cuadro.util.ErrorUso;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UsuariosTest {
    private static final String CLAVE = "una clave larga";
    @TempDir Path carpeta;
    private final Reloj reloj = new Reloj();
    private Base base;
    private Usuarios usuarios;

    @BeforeEach
    void abrir() {
        base = new Base(carpeta.resolve("prueba.db"));
        usuarios = new Usuarios(base, reloj);
        usuarios.crearPrimero("ana", "Ana", CLAVE);
    }

    @AfterEach
    void cerrar() {
        base.close();
    }

    @Test
    void entraSoloConLaClaveCorrecta() {
        assertEquals(Set.of(Permiso.values()), usuarios.entrar("ANA", CLAVE).orElseThrow().permisos());
        assertTrue(usuarios.entrar("ana", "otra clave larga").isEmpty());
        assertTrue(usuarios.entrar("nadie", CLAVE).isEmpty());
    }

    @Test
    void entraConLaCuentaDeLaEmpresa() throws Exception {
        var configuracion = new com.unboundid.ldap.listener.InMemoryDirectoryServerConfig("dc=empresa,dc=es");
        configuracion.addAdditionalBindCredentials("cn=buscador", "secreta");
        try (var servidor = new com.unboundid.ldap.listener.InMemoryDirectoryServer(configuracion)) {
            servidor.startListening();
            servidor.add("dn: dc=empresa,dc=es", "objectClass: domain", "dc: empresa");
            servidor.add("dn: ou=gente,dc=empresa,dc=es", "objectClass: organizationalUnit", "ou: gente");
            servidor.add("dn: uid=eva,ou=gente,dc=empresa,dc=es", "objectClass: inetOrgPerson", "uid: eva", "cn: Eva Ruiz", "sn: Ruiz", "userPassword: clave de eva");
            String url = "ldap://127.0.0.1:" + servidor.getListenPort();
            Directorio directorio = usuarios.directorio();
            directorio.guardar(new Directorio.Conexion(true, url, "cn=buscador", "secreta", "ou=otros,dc=empresa,dc=es\nou=gente,dc=empresa,dc=es", "(uid={0})", "", 3L));
            assertThrows(ErrorUso.class, () -> usuarios.entrar("eva", "clave de eva"), "una base que no existe se dice");
            directorio.guardar(new Directorio.Conexion(true, url, "cn=buscador", "", "ou=gente,dc=empresa,dc=es", "(uid={0})", "", 3L));
            assertTrue(usuarios.entrar("eva", "otra").isEmpty());
            assertTrue(usuarios.entrar("eva", "").isEmpty(), "muchos servidores aceptan una clave vacía");
            assertTrue(usuarios.entrar("*", "clave de eva").isEmpty());
            var eva = usuarios.entrar("eva", "clave de eva").orElseThrow();
            assertEquals("Eva Ruiz", eva.nombre());
            assertTrue(eva.directorio() && eva.permisos().equals(Set.of(Permiso.VER)), eva.toString());
            assertThrows(ErrorUso.class, () -> usuarios.cambiarClave(eva.id(), "clave de eva", CLAVE));
            assertTrue(usuarios.entrar("ana", CLAVE).isPresent(), "las cuentas propias siguen igual");
            assertThrows(ErrorUso.class, () -> usuarios.editar(1, "Ana", List.of(1L), null, true), "tiene que quedar quien pueda entrar sin el directorio");
            directorio.guardar(new Directorio.Conexion(true, url, "", "", "", "", "uid={0},ou=gente,dc=empresa,dc=es", null));
            assertEquals(eva.id(), usuarios.entrar("eva", "clave de eva").orElseThrow().id());
            directorio.guardar(new Directorio.Conexion(false, url, "", "", "", "", "uid={0},ou=gente,dc=empresa,dc=es", null));
            assertTrue(usuarios.entrar("eva", "clave de eva").isEmpty(), "sin el directorio no entra");
            assertEquals("eva", usuarios.probarDirectorio("eva", "clave de eva"));
        }
        assertThrows(ErrorUso.class, () -> usuarios.probarDirectorio("eva", "clave de eva"));
    }

    @Test
    void unaLlaveActuaComoSuCuenta() {
        Llaves llaves = new Llaves(base, usuarios, reloj);
        long eva = usuarios.crear("eva", "Eva", CLAVE, List.of(3L)).id();
        String clave = llaves.crear("Almacén", eva);
        assertEquals("eva", llaves.usuario(clave).orElseThrow().cuenta());
        assertTrue(llaves.usuario(clave + "x").isEmpty() && llaves.usuario("").isEmpty());
        assertFalse(base.consultar("SELECT resumen FROM llave", r -> r.getString(1)).getFirst().contains(clave));
        usuarios.activar(eva, false);
        assertTrue(llaves.usuario(clave).isEmpty());
        usuarios.activar(eva, true);
        llaves.borrar(llaves.listar().getFirst().id());
        assertTrue(llaves.usuario(clave).isEmpty());
    }

    @Test
    void quienAdministraPoneOtraClave() {
        for (int i = 0; i < 5; i++) usuarios.entrar("ana", "incorrecta");
        usuarios.ponerClave(1, "otra clave larga");
        assertTrue(usuarios.entrar("ana", "otra clave larga").isPresent());
        assertThrows(ErrorUso.class, () -> usuarios.ponerClave(1, "corta"));
    }

    @Test
    void laClaveNoSeGuardaALaVista() {
        String guardada = base.consultar("SELECT clave FROM usuario", r -> r.getString(1)).getFirst();
        assertFalse(guardada.contains(CLAVE));
        assertFalse(guardada.equals(Claves.proteger(CLAVE)), "cada clave lleva su propia sal");
    }

    @Test
    void cincoFallosBloqueanLaCuentaUnRato() {
        for (int i = 0; i < 5; i++) usuarios.entrar("ana", "incorrecta");
        assertTrue(usuarios.entrar("ana", CLAVE).isEmpty());
        reloj.ahora = reloj.ahora.plus(Duration.ofMinutes(16));
        assertTrue(usuarios.entrar("ana", CLAVE).isPresent());
    }

    @Test
    void soloHayUnaPrimeraCuenta() {
        assertThrows(ErrorUso.class, () -> usuarios.crearPrimero("eva", "Eva", CLAVE));
    }

    @Test
    void validaLasCuentasNuevas() {
        assertThrows(ErrorUso.class, () -> usuarios.crear("Ana", "Otra", CLAVE, List.of(3L)));
        assertThrows(ErrorUso.class, () -> usuarios.crear("eva", "Eva", "corta", List.of(3L)));
        assertThrows(ErrorUso.class, () -> usuarios.crear("eva", "Eva", CLAVE, List.of(99L)));
        assertEquals(1, usuarios.listar().size());
        assertEquals(Set.of(Permiso.VER), usuarios.crear("eva", "Eva", CLAVE, List.of(3L)).permisos());
    }

    @Test
    void noSePuedeDesactivarLaUltimaAdministracion() {
        long ana = usuarios.listar().getFirst().id();
        assertThrows(ErrorUso.class, () -> usuarios.activar(ana, false));
        assertTrue(usuarios.entrar("ana", CLAVE).isPresent());
    }

    @Test
    void cambiarLaClaveCierraLasDemasSesiones() {
        var antes = usuarios.entrar("ana", CLAVE).orElseThrow();
        assertThrows(ErrorUso.class, () -> usuarios.cambiarClave(antes.id(), "mal", "otra clave larga"));
        usuarios.cambiarClave(antes.id(), CLAVE, "otra clave larga");
        assertTrue(usuarios.entrar("ana", "otra clave larga").orElseThrow().sesion() > antes.sesion());
    }

    private static final class Reloj extends Clock {
        private Instant ahora = Instant.parse("2027-01-01T00:00:00Z");

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zona) { return this; }
        @Override public Instant instant() { return ahora; }
    }

    @Test
    void unRolPuedeLimitarLoQueSeConsulta() {
        base.ejecutar("INSERT INTO departamento (id, codigo, nombre) VALUES (1, 'A', 'A'), (2, 'B', 'B'), (3, 'C', 'C')");
        base.ejecutar("INSERT INTO empleado (id, codigo, nombre) VALUES (1, 'E', 'Eva')");
        base.ejecutar("INSERT INTO empleado_departamento VALUES (1, 2)");
        long id = usuarios.crear("eva", "Eva", CLAVE, List.of(3L)).id();
        assertTrue(usuarios.vista(usuarios.buscar(id).orElseThrow()).permite(3L, null), "un rol sin límites lo ve todo");
        long rol = usuarios.guardarRol(null, "Zona A", List.of(Permiso.VER), List.of(1L), List.of());
        usuarios.editar(id, "Eva", List.of(rol), 1L, false);
        Vista vista = usuarios.vista(usuarios.buscar(id).orElseThrow());
        assertTrue(vista.permite(1L, null) && vista.permite(2L, null) && vista.permite(null, 1L) && vista.permite(null, null));
        assertFalse(vista.permite(3L, null));
        assertThrows(ErrorUso.class, () -> usuarios.borrarRol(rol));
        assertThrows(ErrorUso.class, () -> usuarios.guardarRol(Usuarios.ROL_ADMINISTRACION, "x", List.of(), List.of(), List.of()));
        assertThrows(ErrorUso.class, () -> usuarios.editar(1, "Ana", List.of(rol), null, false), "tiene que quedar quien administre");
    }
}
