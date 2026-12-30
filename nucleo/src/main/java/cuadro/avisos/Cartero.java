package cuadro.avisos;

import java.util.List;

/** Entrega un correo. El núcleo no depende de ninguna biblioteca de correo. */
@FunctionalInterface
public interface Cartero {
    enum Seguridad { NINGUNA, STARTTLS, TLS }

    /** @param usuario vacío si el servidor no pide identificarse */
    record Servidor(boolean activo, String servidor, int puerto, Seguridad seguridad, String usuario, String clave, String remitente) {}

    record Mensaje(List<String> para, String asunto, String html) {}

    /** @throws Exception si el servidor no lo acepta o no responde */
    void enviar(Servidor servidor, Mensaje mensaje) throws Exception;
}
