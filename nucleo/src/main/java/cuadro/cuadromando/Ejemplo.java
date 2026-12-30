package cuadro.cuadromando;

import cuadro.datos.Base;
import cuadro.util.Textos;
import java.util.List;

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

    /** Pone en otro idioma los nombres que trae la aplicación, antes de que nadie los use. */
    public static void traducir(Base base, Textos textos) {
        for (String columna : List.of("rol.nombre", "tarea.nombre", "pronostico.nombre", "formula.nombre", "departamento.nombre", "vision.nombre", "vision.contenido",
                "perspectiva.nombre", "objetivo.nombre", "kpi.nombre", "kpi.unidad")) {
            String tabla = columna.substring(0, columna.indexOf('.'));
            String campo = columna.substring(columna.indexOf('.') + 1);
            for (String texto : base.consultar("SELECT DISTINCT %s FROM %s".formatted(campo, tabla), r -> r.getString(1)))
                base.ejecutar("UPDATE %1$s SET %2$s = ? WHERE %2$s = ?".formatted(tabla, campo), textos.traducir(texto), texto);
        }
    }
}
