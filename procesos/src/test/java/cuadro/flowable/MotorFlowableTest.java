package cuadro.flowable;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.procesos.Motor.Paso;
import cuadro.util.ErrorUso;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MotorFlowableTest {
    private static final String PDCA = "PDCAProjectProcess";
    @TempDir Path carpeta;

    @Test
    void sigueLosPasosYLosConservaAlCerrar() throws Exception {
        try (var motor = new MotorFlowable(carpeta.resolve("procesos"))) {
            assertEquals(List.of("Plan", "Do", "Check", "Action"), motor.procesos().getFirst().pasos());
            assertArrayEquals(getClass().getResourceAsStream("/procesos/" + PDCA + ".bpmn").readAllBytes(), motor.archivo(PDCA));
            motor.iniciar(PDCA, "7", Map.of("cuserid", "ana"));
            responder(motor, "Plan", "Y");
            responder(motor, "Do", "N");
            responder(motor, "Plan", "N");
        }
        try (var motor = new MotorFlowable(carpeta.resolve("procesos"))) {
            for (String paso : List.of("Plan", "Do", "Check")) responder(motor, paso, "Y");
            byte[] png = motor.diagrama(PDCA, "7");
            assertEquals("PNG", new String(png, 1, 3, StandardCharsets.US_ASCII));
            java.nio.file.Files.write(Path.of("target/diagrama.png"), png);
            responder(motor, "Action", "Y");
            assertTrue(motor.pendientes().isEmpty());
        }
    }

    @Test
    void unaVersionNuevaNoCambiaLoQueYaEstaEnMarcha() {
        try (var motor = new MotorFlowable(carpeta.resolve("procesos"))) {
            motor.iniciar(PDCA, "1", Map.of("cuserid", "ana"));
            String original = new String(motor.archivo(PDCA), StandardCharsets.UTF_8);
            motor.instalar(original.replace("name=\"Plan\"", "name=\"Preparar\"").getBytes(StandardCharsets.UTF_8));
            motor.iniciar(PDCA, "2", Map.of("cuserid", "ana"));
            assertEquals(List.of("Plan", "Preparar"), motor.pendientes().stream().map(Paso::nombre).sorted().toList());
            assertEquals(2, motor.procesos().getFirst().version());
            motor.anular(PDCA, "1");
            motor.anular(PDCA, "1");
            assertEquals(1, motor.pendientes().size());
        }
    }

    @Test
    void unProcesoNoPuedeEjecutarProgramas() {
        try (var motor = new MotorFlowable(carpeta.resolve("procesos"))) {
            String bueno = new String(motor.archivo(PDCA), StandardCharsets.UTF_8);
            for (String malo : List.of("no es xml", "<a/>",
                    bueno.replace("${ confirm == \"Y\" }", "${''.getClass().forName('java.lang.Runtime')}"),
                    bueno.replace("activiti:assignee=\"${cuserid}\"", "activiti:assignee=\"&#36;{cuserid.length()}\""),
                    bueno.replace("activiti:assignee=\"${cuserid}\"", "activiti:assignee=\"#{x()}\""),
                    bueno.replace("<endEvent", "<serviceTask id=\"s\" activiti:class=\"x.Y\"></serviceTask><endEvent"),
                    bueno.replace("<endEvent", "<scriptTask id=\"s\" scriptFormat=\"groovy\"><script>1</script></scriptTask><endEvent"),
                    bueno.replace("?>", "?><!DOCTYPE d [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>")))
                assertThrows(ErrorUso.class, () -> motor.instalar(malo.getBytes(StandardCharsets.UTF_8)), malo.substring(0, Math.min(60, malo.length())));
            assertThrows(ErrorUso.class, () -> motor.archivo("otro"));
        }
    }

    private static void responder(MotorFlowable motor, String nombre, String respuesta) {
        Paso paso = motor.pendientes().getFirst();
        assertEquals(nombre, paso.nombre());
        assertEquals("7", paso.elemento());
        motor.completar(paso.id(), Map.of("confirm", respuesta, "cuserid", "ana"));
    }
}
