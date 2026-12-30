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
}
