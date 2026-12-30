package cuadro.avisos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.avisos.Agenda.Anuncio;
import cuadro.avisos.Agenda.Nota;
import cuadro.avisos.Cartero.Mensaje;
import cuadro.avisos.Cartero.Seguridad;
import cuadro.avisos.Cartero.Servidor;
import cuadro.avisos.Correo.Estado;
import cuadro.avisos.Tareas.Avisar;
import cuadro.avisos.Tareas.Aviso;
import cuadro.avisos.Tareas.Cuando;
import cuadro.avisos.Tareas.Tarea;
import cuadro.avisos.Tareas.Tipo;
import cuadro.calculo.Frecuencia;
import cuadro.cuadromando.Ajustes;
import cuadro.cuadromando.CuadroMando;
import cuadro.cuadromando.Ejemplo;
import cuadro.cuadromando.Historico;
import cuadro.cuadromando.Historico.Nivel;
import cuadro.datos.Base;
import cuadro.programas.Interprete;
import cuadro.programas.Programas;
import cuadro.seguridad.Usuarios;
import cuadro.util.ErrorUso;
import cuadro.util.Textos;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AvisosTest {
    /** Se adelanta a mano. */
    private static final class Reloj extends Clock {
        private Instant ahora = Instant.parse("2021-06-14T10:00:00Z"); // lunes

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zona) {
            return this;
        }

        @Override
        public Instant instant() {
            return ahora;
        }

        void pasan(Duration tiempo) {
            ahora = ahora.plus(tiempo);
        }
    }

    @TempDir Path carpeta;
    private final Reloj reloj = new Reloj();
    private final List<Mensaje> enviados = new ArrayList<>();
    private boolean averiado;
    private Base base;
    private Correo correo;
    private Agenda agenda;
    private Tareas tareas;

    @BeforeEach
    void abrir() {
        base = new Base(carpeta.resolve("prueba.db"));
        Ejemplo.cargarFormula(base);
        Ejemplo.cargarDatos(base);
        new Usuarios(base, reloj).crearPrimero("ana", "Ana", "una clave larga");
        correo = new Correo(base, (_, m) -> {
            if (averiado) throw new IOException("No contesta");
            enviados.add(m);
        }, reloj);
        correo.guardarServidor(new Servidor(true, "smtp.example.org", 587, Seguridad.STARTTLS, "ana", "secreta", "ana@example.org"));
        agenda = new Agenda(base, correo);
        tareas = new Tareas(base, new Historico(base, new CuadroMando(base, new Programas(base, Interprete.NINGUNO))), new Ajustes(base), correo, Interprete.NINGUNO, null, () -> { }, reloj, () -> Textos.ESPANOL);
    }

    @AfterEach
    void cerrar() {
        base.close();
    }

    @Test
    void losCorreosLlevanElDisenoElegido() {
        Ajustes ajustes = new Ajustes(base);
        assertThrows(ErrorUso.class, () -> ajustes.guardar(java.util.Map.of(Ajustes.Ajuste.PLANTILLA_CORREO, "<p>Hola</p>")));
        ajustes.guardar(java.util.Map.of(Ajustes.Ajuste.PLANTILLA_CORREO, "<h1>${titulo}</h1>${mensaje}<hr>"));
        correo.encolarTexto("eva@example.org", "A & B", "uno\n<dos>");
        correo.enviarPendientes();
        assertEquals("<h1>A &amp; B</h1><p>uno<br>&lt;dos&gt;</p><hr>", enviados.getFirst().html());
    }

    @Test
    void sabeCuandoTocabaPorUltimaVez() {
        LocalDateTime lunes = LocalDateTime.of(2021, 6, 14, 10, 5, 30);
        assertEquals("2021-06-14T10:05", new Cuando(null, null, null).anterior(lunes).toString());
        assertEquals("2021-06-14T09:30", new Cuando(null, null, 30).anterior(lunes).toString());
        assertEquals("2021-06-13T23:00", new Cuando(null, 23, 0).anterior(lunes).toString());
        assertEquals("2021-06-08T10:59", new Cuando(2, 10, null).anterior(lunes).toString());
        assertEquals("2021-06-07T10:06", new Cuando(1, 10, 6).anterior(lunes).toString());
    }

    @Test
    void haceUnaVezLoQueTocabaConLaAplicacionCerrada() {
        tareas.hacerPendientes();
        assertEquals(1, tareas.ejecuciones(1).size(), "la primera vez, al abrir");
        tareas.hacerPendientes();
        assertEquals(1, tareas.ejecuciones(1).size());
        reloj.pasan(Duration.ofMinutes(31));
        tareas.hacerPendientes();
        assertEquals(2, tareas.ejecuciones(1).size());
        reloj.pasan(Duration.ofDays(5));
        tareas.hacerPendientes();
        tareas.hacerPendientes();
        assertEquals(3, tareas.ejecuciones(1).size());
        assertEquals("", tareas.ejecuciones(1).getFirst().error());
    }

    @Test
    void enviaLasPuntuacionesDelUltimoDiaGuardado() {
        tareas.hacer(1);
        reloj.pasan(Duration.ofDays(3)); // cerrada el fin de semana
        tareas.guardar(aviso(null, new BigDecimal("60")));
        tareas.hacerPendientes();
        correo.enviarPendientes();
        assertEquals(0, enviados.size(), "una tarea nueva espera a su hora");
        tareas.hacer(3);
        correo.enviarPendientes();
        Mensaje m = enviados.getFirst();
        assertEquals(List.of("eva@example.org", "luis@example.org"), m.para());
        assertEquals("Puntuaciones del 2021-06-14", m.asunto());
        assertTrue(m.html().contains(">Ventas<") && m.html().contains(">57,00<") && !m.html().contains("Visión de ejemplo"), m.html());
        assertTrue(!m.html().contains("Expansión"), "tiene 62 y el máximo es 60");
    }

    @Test
    void avisaCuandoUnaTareaFalla() {
        correo.guardarServidor(new Servidor(false, "smtp.example.org", 587, Seguridad.STARTTLS, "ana", "", "ana@example.org"));
        tareas.guardar(aviso(null, null));
        assertTrue(tareas.hacer(3).error().contains("desactivado"));
        assertEquals("ana@example.org", correo.listar().getFirst().para());
        assertThrows(ErrorUso.class, () -> tareas.guardar(aviso(null, null)), "nombre repetido");
        tareas.guardar(aviso(3L, null));
        tareas.borrar(3);
    }

    @Test
    void elCorreoSeReintentaYNoSePierde() {
        averiado = true;
        correo.encolar("eva@example.org; luis@example.org", "Hola", "<p>Hola</p>");
        correo.enviarPendientes();
        assertEquals("No contesta", correo.listar().getFirst().error());
        averiado = false;
        correo.enviarPendientes();
        assertEquals(0, enviados.size(), "espera antes de insistir");
        reloj.pasan(Duration.ofMinutes(1));
        correo.enviarPendientes();
        assertEquals(1, enviados.size());
        assertEquals(Estado.ENVIADO, correo.listar().getFirst().estado());
        averiado = true;
        correo.encolar("eva@example.org", "Otra", "");
        for (int i = 0; i < 8; i++) {
            correo.enviarPendientes();
            reloj.pasan(Duration.ofHours(3));
        }
        assertEquals(Estado.FALLIDO, correo.listar().getFirst().estado());
        correo.reintentar(2);
        averiado = false;
        correo.enviarPendientes();
        assertEquals(2, enviados.size());
        assertThrows(ErrorUso.class, () -> correo.encolar("sin arroba", "", ""));
    }

    @Test
    void laClaveSeConservaSoloParaElMismoServidor() {
        correo.guardarServidor(new Servidor(true, "smtp.example.org", 465, Seguridad.TLS, "ana", "", "ana@example.org"));
        assertEquals("secreta", correo.servidor().orElseThrow().clave());
        assertThrows(ErrorUso.class, () -> correo.guardarServidor(new Servidor(true, "otro.example.org", 465, Seguridad.TLS, "ana", "", "ana@example.org")));
    }

    @Test
    void lasNotasAvisanUnaVezASuHora() {
        LocalDate hoy = LocalDate.of(2021, 6, 14);
        LocalDateTime ahora = LocalDateTime.now(reloj);
        agenda.guardarNota(1, new Nota(null, hoy, LocalTime.of(10, 30), LocalTime.of(11, 0), "<Reunión>", "", "eva@example.org"), ahora);
        agenda.guardarNota(1, new Nota(null, hoy, LocalTime.of(9, 0), LocalTime.of(9, 30), "Pasada", "", "eva@example.org"), ahora);
        agenda.avisar(ahora);
        assertEquals(0, correo.listar().size());
        agenda.avisar(ahora.plusMinutes(30));
        agenda.avisar(ahora.plusMinutes(31));
        assertEquals(1, correo.listar().size());
        correo.enviarPendientes();
        assertTrue(enviados.getFirst().html().contains("&lt;Reunión&gt;"));
        assertEquals(List.of("Pasada", "<Reunión>"), agenda.notas(1, hoy).stream().map(Nota::titulo).toList());
        assertTrue(agenda.notas(2, hoy).isEmpty(), "cada persona ve solo las suyas");
    }

    @Test
    void losAnunciosSeVenEnSuMomento() {
        agenda.guardarAnuncio(new Anuncio(null, "Para todos", "", null, LocalDate.of(2021, 6, 1), LocalDate.of(2021, 6, 30), LocalTime.of(9, 0), LocalTime.of(18, 0)));
        agenda.guardarAnuncio(new Anuncio(null, "Para Ana", "", 1L, LocalDate.of(2021, 6, 14), LocalDate.of(2021, 6, 14), LocalTime.MIN, LocalTime.of(23, 59)));
        assertEquals(2, agenda.vigentes(1, LocalDateTime.of(2021, 6, 14, 18, 0, 40)).size());
        assertEquals(1, agenda.vigentes(1, LocalDateTime.of(2021, 6, 14, 18, 1)).size());
        assertEquals(1, agenda.vigentes(7, LocalDateTime.of(2021, 6, 14, 12, 0)).size());
        assertEquals(0, agenda.vigentes(1, LocalDateTime.of(2021, 7, 1, 12, 0)).size());
    }

    private static Tarea aviso(Long id, BigDecimal maximo) {
        return new Tarea(id, "Puntuaciones", Tipo.AVISO_PUNTUACIONES, true, new Cuando(null, 8, 0), Avisar.FALLO, "ana@example.org",
                new Aviso("eva@example.org, luis@example.org", Frecuencia.ANUAL, null, null, null, Nivel.KPI, null, maximo), null, null, null);
    }
}
