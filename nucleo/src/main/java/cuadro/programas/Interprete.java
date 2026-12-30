package cuadro.programas;

import cuadro.calculo.ErrorFormula;
import java.util.Map;

/** Ejecuta código escrito por quien administra. Lanza {@link ErrorFormula} si falla o tarda demasiado. */
public interface Interprete extends AutoCloseable {
    /** Lo que el código puede hacer con la base de datos, a través de la variable «conexion». */
    enum Acceso { NINGUNO, LECTURA, COMPLETO }

    /**
     * @param valor la variable «resultado» (también «ans» o «score», como en bamboobsc) o, si no la hay, la última expresión
     * @param variables las recibidas, con los cambios que haya hecho el código
     * @param salida lo que ha escrito por pantalla
     */
    record Resultado(Object valor, Map<String, Object> variables, String salida) {}

    Resultado ejecutar(Lenguaje lenguaje, String texto, Map<String, ?> variables, Acceso acceso);

    /** Solo mira si está bien escrito. */
    void comprobar(Lenguaje lenguaje, String texto);

    @Override
    void close();

    /** Para usar la aplicación sin código. */
    Interprete NINGUNO = new Interprete() {
        @Override
        public Resultado ejecutar(Lenguaje lenguaje, String texto, Map<String, ?> variables, Acceso acceso) {
            throw new ErrorFormula("El lenguaje " + lenguaje + " no está instalado");
        }

        @Override
        public void comprobar(Lenguaje lenguaje, String texto) {
            ejecutar(lenguaje, texto, Map.of(), Acceso.NINGUNO);
        }

        @Override
        public void close() {}
    };
}
