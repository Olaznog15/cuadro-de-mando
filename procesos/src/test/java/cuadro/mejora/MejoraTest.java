package cuadro.mejora;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.calculo.Frecuencia;
import cuadro.cuadromando.Ejemplo;
import cuadro.cuadromando.Filtro;
import cuadro.datos.Base;
import cuadro.flowable.MotorFlowable;
import cuadro.mejora.Evaluaciones.Nivel;
import cuadro.mejora.Evaluaciones.Pregunta;
import cuadro.mejora.Evaluaciones.Respuesta;
import cuadro.mejora.Proyectos.Fase;
import cuadro.mejora.Proyectos.Tarea;
import cuadro.procesos.Aprobaciones;
import cuadro.procesos.Aprobaciones.Decision;
import cuadro.procesos.Tramite;
import cuadro.seguridad.Usuarios;
import cuadro.seguridad.Usuarios.Usuario;
import cuadro.util.ErrorUso;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** PDCA y evaluaciones con el motor de procesos de verdad. */
class MejoraTest {
    private static final LocalDate UNO = LocalDate.of(2026, 1, 1);
    private static final LocalDate DOS = LocalDate.of(2026, 6, 30);
    private static final Decision SI = new Decision(true, "", false);
    private static final Decision NO = new Decision(false, "Faltan datos", false);
    @TempDir Path carpeta;
    private Base base;
    private MotorFlowable motor;
    private Aprobaciones aprobaciones;
    private Proyectos proyectos;
    private Evaluaciones evaluaciones;
    private Usuario ana;
    private Usuario luis;
    private Usuario eva;

    @BeforeEach
    void abrir() {
        base = new Base(carpeta.resolve("prueba.db"));
        Ejemplo.cargarFormula(base);
        Ejemplo.cargarDatos(base);
        for (String e : List.of("Eva", "Luis", "Marta")) base.ejecutar("INSERT INTO empleado (codigo, nombre) VALUES (?, ?)", e, e);
        Usuarios usuarios = new Usuarios(base, Clock.systemUTC());
        ana = usuarios.crearPrimero("ana", "Ana", "una clave larga");
        luis = usuarios.crear("luis", "Luis", "una clave larga", List.of(2L));
        eva = usuarios.crear("eva", "Eva", "una clave larga", List.of(3L));
        motor = new MotorFlowable(carpeta.resolve("procesos"));
        aprobaciones = new Aprobaciones(base, motor, Clock.systemDefaultZone());
        proyectos = new Proyectos(base, aprobaciones);
        evaluaciones = new Evaluaciones(base, aprobaciones);
    }

    @AfterEach
    void cerrar() {
        motor.close();
        base.close();
    }

    @Test
    void unProyectoVuelveAtrasAlRechazarYContinuaEnOtro() {
        long id = proyectos.guardar(null, datos(new Tarea(null, Fase.PLANIFICAR, "Preparar", "", UNO, DOS, List.of(1L))));
        long tarea = proyectos.leer(id).datos().tareas().getFirst().id();
        proyectos.guardarAdjunto(id, tarea, "plan.txt", new byte[] {1, 2});
        proyectos.guardarAdjunto(id, null, "todo.txt", new byte[] {3});
        proyectos.solicitar(id, luis);
        assertThrows(ErrorUso.class, () -> proyectos.solicitar(id, luis), "ya está en marcha");
        assertThrows(ErrorUso.class, () -> proyectos.borrar(id));
        assertFalse(aprobaciones.pendientes(eva).getFirst().puede());
        assertThrows(ErrorUso.class, () -> responder(id, "Plan", SI, eva));
        assertThrows(ErrorUso.class, () -> responder(id, "Plan", new Decision(false, " ", false), luis), "sin motivo");
        responder(id, "Plan", SI, luis);
        responder(id, "Do", NO, luis);
        for (String paso : List.of("Plan", "Do", "Check")) responder(id, paso, SI, luis);
        assertFalse(proyectos.leer(id).aprobado());
        responder(id, "Action", new Decision(true, "Bien", true), ana);
        assertTrue(proyectos.leer(id).aprobado());
        assertEquals(List.of("Plan", "Do", "Plan", "Do", "Check", "Action"), aprobaciones.respuestas(Tramite.PDCA, id).stream().map(Aprobaciones.Respuesta::paso).toList());
        assertThrows(ErrorUso.class, () -> proyectos.guardar(id, proyectos.leer(id).datos()), "aprobado ya no cambia");

        var nuevo = proyectos.leer(proyectos.listar().getFirst().id());
        assertEquals("Vender más (continuación)", nuevo.datos().nombre());
        assertEquals(List.of(id, nuevo.id()), nuevo.cadena().stream().map(o -> o.id()).toList());
        assertEquals(nuevo.cadena(), proyectos.leer(id).cadena());
        assertEquals(List.of("todo.txt", "plan.txt"), proyectos.adjuntos(nuevo.id()).stream().map(Proyectos.Adjunto::nombre).toList());
        assertEquals(nuevo.datos().tareas().getFirst().id(), proyectos.adjuntos(nuevo.id()).get(1).tarea());
        assertThrows(ErrorUso.class, () -> proyectos.borrar(id), "otro lo continúa");
        proyectos.borrar(nuevo.id());
        proyectos.borrar(id);
        assertTrue(aprobaciones.respuestas(Tramite.PDCA, id).isEmpty());
    }

    @Test
    void editarConservaLosArchivosDeLasTareasQueQuedan() {
        Tarea a = new Tarea(null, Fase.HACER, "A", "", UNO, DOS, List.of());
        long id = proyectos.guardar(null, datos(a, a));
        var tareas = proyectos.leer(id).datos().tareas();
        for (Tarea t : tareas) proyectos.guardarAdjunto(id, t.id(), "de " + t.id(), new byte[] {1});
        proyectos.guardar(id, datos(tareas.getLast(), a));
        assertEquals(List.of(tareas.getLast().id()), proyectos.adjuntos(id).stream().map(Proyectos.Adjunto::tarea).toList());
        assertThrows(ErrorUso.class, () -> proyectos.guardar(id, datos(tareas.getFirst())), "esa tarea ya se quitó");
        assertThrows(ErrorUso.class, () -> proyectos.guardar(null, datos()));
        base.ejecutar("UPDATE kpi SET activo = 0 WHERE id = 1");
        proyectos.guardar(id, datos(a));
        assertThrows(ErrorUso.class, () -> proyectos.guardar(null, datos(a)), "un KPI inactivo no se puede elegir");
        proyectos.solicitar(id, luis);
        aprobaciones.anular(Tramite.PDCA, id);
        proyectos.borrar(id);
    }

    @Test
    void laEvaluacionSePublicaAlAprobarlaYCalculaLaMedia() {
        long id = evaluaciones.guardar(null, evaluacion("Anual"));
        assertThrows(ErrorUso.class, () -> evaluaciones.guardar(null, evaluacion("Anual")));
        assertTrue(evaluaciones.encargos(2).isEmpty(), "sin publicar no se responde");
        evaluaciones.solicitar(id, luis);
        evaluar(id, "To apply", NO, luis);
        assertTrue(aprobaciones.pendientes(ana).isEmpty(), "rechazar la solicitud la termina");
        assertFalse(evaluaciones.leer(id).publicada());
        evaluaciones.solicitar(id, luis);
        evaluar(id, "To apply", SI, luis);
        assertThrows(ErrorUso.class, () -> evaluar(id, "HR Manager Approval", SI, luis));
        evaluar(id, "HR Manager Approval", SI, ana);
        assertTrue(evaluaciones.leer(id).publicada());

        var preguntas = evaluaciones.leer(id).datos().preguntas();
        assertEquals(1, evaluaciones.encargos(2).size());
        assertThrows(ErrorUso.class, () -> evaluaciones.evaluar(id, 1, 1, respuestas(preguntas, 1, 1)), "no le toca");
        assertThrows(ErrorUso.class, () -> evaluaciones.evaluar(id, 1, 2, respuestas(preguntas, 9, 1)), "nivel inventado");
        assertThrows(ErrorUso.class, () -> evaluaciones.evaluar(id, 1, 2, respuestas(preguntas.subList(0, 1), 1)), "falta una");
        evaluaciones.evaluar(id, 1, 2, respuestas(preguntas, 1, 3));
        evaluaciones.evaluar(id, 1, 2, respuestas(preguntas, 2, 3));
        evaluaciones.evaluar(id, 1, 3, respuestas(preguntas, 3, 0));
        var informe = evaluaciones.informe(id, 1);
        assertEquals(List.of("2.5", "1.5"), informe.resultados().stream().map(r -> r.media().toString()).toList());
        assertEquals(List.of(0, 1, 1), informe.resultados().getFirst().votos().subList(1, 4));
        assertEquals(2, informe.respuestas());
        evaluaciones.borrar(id);
    }

    @Test
    void losRolesDeCadaPasoSePuedenCambiar() {
        long id = proyectos.guardar(null, datos(new Tarea(null, Fase.HACER, "A", "", UNO, DOS, List.of())));
        proyectos.solicitar(id, luis);
        aprobaciones.ponerRoles("PDCAProjectProcess", "Plan", List.of(3L));
        assertThrows(ErrorUso.class, () -> responder(id, "Plan", SI, luis));
        responder(id, "Plan", SI, eva);
        assertThrows(ErrorUso.class, () -> aprobaciones.ponerRoles("PDCAProjectProcess", "Otro", List.of(3L)));
        assertThrows(ErrorUso.class, () -> aprobaciones.ponerRoles("PDCAProjectProcess", "Do", List.of(99L)));
        assertEquals(List.of(2L), aprobaciones.roles("PDCAProjectProcess", "Do"));
    }

    private void responder(long id, String paso, Decision decision, Usuario quien) {
        proyectos.responder(id, pendiente(Tramite.PDCA, id, paso), decision, quien);
    }

    private void evaluar(long id, String paso, Decision decision, Usuario quien) {
        evaluaciones.responder(id, pendiente(Tramite.EVALUACION, id, paso), decision, quien);
    }

    private String pendiente(Tramite tramite, long id, String paso) {
        var p = aprobaciones.pendientes(tramite, id, ana).getFirst();
        assertEquals(paso, p.nombre());
        return p.id();
    }

    private static Proyectos.Datos datos(Tarea... tareas) {
        return new Proyectos.Datos("Vender más", "", UNO, DOS, new Filtro(Frecuencia.ANUAL, UNO, DOS, null, null), List.of(2L), List.of(1L), List.of(1L), List.of(tareas));
    }

    private static Evaluaciones.Datos evaluacion(String nombre) {
        return new Evaluaciones.Datos(nombre, 2026, "", List.of(new Pregunta(null, "Trato", ""), new Pregunta(null, "Orden", "")),
                List.of(new Nivel(0, "Nulo"), new Nivel(1, "Bajo"), new Nivel(2, "Medio"), new Nivel(3, "Alto")), List.of(1L), List.of(2L, 3L));
    }

    private static List<Respuesta> respuestas(List<Pregunta> preguntas, int... valores) {
        return java.util.stream.IntStream.range(0, preguntas.size()).mapToObj(i -> new Respuesta(preguntas.get(i).id(), valores[i], "")).toList();
    }
}
