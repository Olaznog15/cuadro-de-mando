package cuadro.procesos;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Motor que sigue los pasos de un proceso definido en un archivo BPMN. El núcleo no depende de ninguno en particular. */
public interface Motor extends AutoCloseable {
    /** @param pasos nombres de las tareas que responde una persona, en el orden del archivo */
    record Proceso(String clave, String nombre, int version, List<String> pasos) {}

    /** @param elemento lo que se está aprobando */
    record Paso(String id, String proceso, String elemento, String nombre) {}

    List<Proceso> procesos();

    /** Añade un proceso o una versión nueva. Lo que ya está en marcha sigue con la versión con la que empezó. */
    void instalar(byte[] bpmn);

    byte[] archivo(String proceso);

    /** @param elemento null para dibujar el proceso sin marcar por dónde va */
    byte[] diagrama(String proceso, String elemento);

    void iniciar(String proceso, String elemento, Map<String, Object> variables);

    List<Paso> pendientes();

    void completar(String paso, Map<String, Object> variables);

    void anular(String proceso, String elemento);

    /** Copia todos sus datos en un archivo zip, sin parar. Si todavía no hay datos, no lo crea. */
    void copiar(Path destino);

    @Override
    void close();
}
