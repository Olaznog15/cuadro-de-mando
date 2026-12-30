package cuadro.cuadromando;

import cuadro.datos.Base;

/** Fórmula habitual y organización inventada para probar la aplicación. */
public final class Ejemplo {
    private Ejemplo() {}

    public static void cargarFormula(Base base) {
        base.ejecutar("INSERT INTO formula (id, codigo, nombre, texto) VALUES (1, 'F001', 'Porcentaje del objetivo', ?)",
                Base.leerRecurso("/ejemplo/F001.txt"));
    }

    public static void cargarDatos(Base base) {
        base.ejecutarRecurso("/ejemplo/datos.sql");
    }
}
