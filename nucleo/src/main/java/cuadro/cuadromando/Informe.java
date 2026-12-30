package cuadro.cuadromando;

import cuadro.calculo.Puntuacion;
import cuadro.calculo.Valoracion;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Cuadro de mando calculado: la visión, con sus perspectivas, objetivos y KPI. */
public record Informe(List<String> columnas, Nodo vision) {
    /**
     * @param valoracion solo en los KPI con puntuación
     * @param periodos puntuación de cada columna
     */
    public record Nodo(long id, String nombre, BigDecimal peso, BigDecimal objetivo, String unidad,
            Puntuacion puntuacion, Color color, Valoracion valoracion, Map<String, Periodo> periodos, List<Nodo> hijos) {}

    public record Periodo(Puntuacion puntuacion, Color color) {}

    public record Color(String texto, String fondo) {}
}
