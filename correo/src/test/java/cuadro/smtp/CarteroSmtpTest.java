package cuadro.smtp;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cuadro.avisos.Cartero.Mensaje;
import cuadro.avisos.Cartero.Seguridad;
import cuadro.avisos.Cartero.Servidor;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class CarteroSmtpTest {
    private static final Mensaje MENSAJE = new Mensaje(List.of("eva@example.org", "luis@example.org"), "Año\r\nBcc: x@example.org", "<p>Señal</p>");

    @Test
    void entregaElCorreo() throws Exception {
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            var recibido = CompletableFuture.supplyAsync(() -> atender(s));
            new CarteroSmtp().enviar(servidor(s, Seguridad.NINGUNA, "ana"), MENSAJE);
            String todo = recibido.get();
            assertTrue(todo.contains("AUTH") && todo.contains("RCPT TO:<eva@example.org>") && todo.contains("RCPT TO:<luis@example.org>"), todo);
            assertTrue(todo.contains("Content-Type: text/html; charset=UTF-8"), todo);
            assertTrue(todo.lines().noneMatch(l -> l.startsWith("Bcc:")), "el asunto no puede añadir cabeceras");
        }
    }

    @Test
    void noEnviaSinCifrarSiSePideCifrado() throws Exception {
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            var recibido = CompletableFuture.supplyAsync(() -> atender(s));
            assertThrows(Exception.class, () -> new CarteroSmtp().enviar(servidor(s, Seguridad.STARTTLS, "ana"), MENSAJE));
            assertTrue(!recibido.get().contains("AUTH"), "tampoco la contraseña");
        }
    }

    private static Servidor servidor(ServerSocket s, Seguridad seguridad, String usuario) {
        return new Servidor(true, "127.0.0.1", s.getLocalPort(), seguridad, usuario, "secreta", "ana@example.org");
    }

    /** Servidor SMTP mínimo. Devuelve todo lo que ha recibido. */
    private static String atender(ServerSocket s) {
        StringBuilder todo = new StringBuilder();
        try (var c = s.accept(); var entrada = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
            var salida = c.getOutputStream();
            salida.write("220 hola\r\n".getBytes(StandardCharsets.US_ASCII));
            boolean datos = false;
            for (String linea; (linea = entrada.readLine()) != null;) {
                todo.append(linea).append('\n');
                if (datos && !linea.equals(".")) continue;
                String respuesta = datos ? "250 ok" : linea.startsWith("EHLO") ? "250-hola\r\n250 AUTH PLAIN" : linea.startsWith("AUTH") ? "235 ok"
                        : linea.equals("DATA") ? "354 sigue" : linea.equals("QUIT") ? "221 adiós" : "250 ok";
                datos = linea.equals("DATA");
                salida.write((respuesta + "\r\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            todo.append(e);
        }
        return todo.toString();
    }
}
