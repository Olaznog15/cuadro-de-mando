package cuadro.cuadromando;

import cuadro.calculo.Agregacion;
import cuadro.calculo.Puntuacion;
import cuadro.calculo.Valoracion;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Cuadro de mando calculado: la visión, con sus perspectivas, objetivos y KPI. */
public record Informe(List<String> columnas, Nodo vision) {
    /**
     * @param valoracion null si no hay puntuación o no hay con qué compararla
     * @param periodos puntuación de cada columna
     */
    public record Nodo(long id, String nombre, BigDecimal peso, BigDecimal objetivo, String unidad,
            Puntuacion puntuacion, Color color, Valoracion valoracion, Map<String, Periodo> periodos, Detalle detalle, List<Nodo> hijos) {}

    /** Datos que no cambian con el periodo. En los niveles que agrupan KPI, los que no se aplican son null. */
    public record Detalle(String descripcion, BigDecimal maximo, BigDecimal minimo, String formula, Agregacion agregacion,
            Valoracion.Criterio criterio) {}

    public record Periodo(Puntuacion puntuacion, Color color) {}

    public record Color(String texto, String fondo) {}
}
