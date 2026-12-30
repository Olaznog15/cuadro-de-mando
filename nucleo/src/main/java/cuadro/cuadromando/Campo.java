package cuadro.cuadromando;

import java.util.List;

/**
 * Un dato editable de una ficha. La interfaz dibuja el formulario a partir de esta definición.
 *
 * @param opciones valores admitidos, solo en OPCION
 * @param destino ficha a la que apunta, solo en ENLACE y ENLACES
 */
public record Campo(String nombre, Clase clase, boolean obligatorio, List<String> opciones, Ficha destino) {
    public enum Clase { TEXTO, PARRAFO, CODIGO, DECIMAL, FECHA, CASILLA, OPCION, ENLACE, ENLACES, FUENTE, CLAVE }

    static Campo texto(String nombre) {
        return new Campo(nombre, Clase.TEXTO, true, List.of(), null);
    }

    static Campo parrafo(String nombre) {
        return new Campo(nombre, Clase.PARRAFO, false, List.of(), null);
    }

    static Campo codigo(String nombre) {
        return new Campo(nombre, Clase.CODIGO, true, List.of(), null);
    }

    static Campo decimal(String nombre) {
        return new Campo(nombre, Clase.DECIMAL, true, List.of(), null);
    }

    static Campo fecha(String nombre) {
        return new Campo(nombre, Clase.FECHA, true, List.of(), null);
    }

    static Campo casilla(String nombre) {
        return new Campo(nombre, Clase.CASILLA, false, List.of(), null);
    }

    /** Una de las fuentes de {@link cuadro.consultas.Consultas}; ninguna son los datos de la aplicación. */
    static Campo fuente(String nombre) {
        return new Campo(nombre, Clase.FUENTE, false, List.of(), null);
    }

    /** Una contraseña. No se enseña nunca, y si se deja vacía se conserva la guardada. */
    static Campo clave(String nombre) {
        return new Campo(nombre, Clase.CLAVE, false, List.of(), null);
    }

    static Campo opcion(String nombre, List<String> opciones) {
        return new Campo(nombre, Clase.OPCION, true, opciones, null);
    }

    static Campo enlace(String nombre, Ficha destino) {
        return new Campo(nombre, Clase.ENLACE, true, List.of(), destino);
    }

    /** Varios enlaces, guardados en la tabla «ficha_nombre». */
    static Campo enlaces(String nombre, Ficha destino) {
        return new Campo(nombre, Clase.ENLACES, false, List.of(), destino);
    }

    Campo opcional() {
        return new Campo(nombre, clase, false, opciones, destino);
    }
}
