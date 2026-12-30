package cuadro.cuadromando;

import cuadro.calculo.Calculadora;
import cuadro.calculo.Formula;
import cuadro.calculo.Puntuacion;
import cuadro.cuadromando.Informe.Nodo;
import cuadro.datos.Base;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Compara cada KPI entre dos periodos, que pueden tener departamento o empleado distintos. */
public final class Tendencias {
    /** @param columnas cambio de cada columna; vacía si los dos periodos no se dividen igual */
    public record Linea(String nombre, Puntuacion actual, Puntuacion anterior, Puntuacion cambio, List<Puntuacion> columnas) {}

    /** @param columnas pares «anterior → actual» que se comparan */
    public record Comparacion(List<String> columnas, List<Linea> lineas) {}

    private final Base base;
    private final CuadroMando cuadro;

    public Tendencias(Base base, CuadroMando cuadro) {
        this.base = base;
        this.cuadro = cuadro;
    }

    public Comparacion comparar(long vision, Filtro actual, Filtro anterior) {
        return base.transaccion(() -> {
            Informe a = cuadro.informe(vision, actual);
            Informe b = cuadro.informe(vision, anterior);
            boolean mismasColumnas = actual.frecuencia() == anterior.frecuencia() && a.columnas().size() == b.columnas().size();
            Map<Long, Nodo> anteriores = new HashMap<>();
            kpis(b.vision()).forEach(k -> anteriores.put(k.id(), k));
            Map<Long, Formula> formulas = formulas();
            List<Linea> lineas = kpis(a.vision()).filter(k -> anteriores.containsKey(k.id()))
                    .map(k -> linea(k, anteriores.get(k.id()), formulas.get(k.id()), mismasColumnas)).toList();
            List<String> columnas = new ArrayList<>();
            if (mismasColumnas)
                for (int i = 0; i < a.columnas().size(); i++) columnas.add(b.columnas().get(i) + " → " + a.columnas().get(i));
            return new Comparacion(columnas, lineas);
        });
    }

    private static Linea linea(Nodo actual, Nodo anterior, Formula formula, boolean mismasColumnas) {
        List<Puntuacion> columnas = new ArrayList<>();
        if (mismasColumnas) {
            var previas = anterior.periodos().values().iterator();
            for (var p : actual.periodos().values())
                columnas.add(Calculadora.cambio(formula, p.puntuacion(), previas.next().puntuacion()));
        }
        return new Linea(actual.nombre(), actual.puntuacion(), anterior.puntuacion(),
                Calculadora.cambio(formula, actual.puntuacion(), anterior.puntuacion()), columnas);
    }

    private Map<Long, Formula> formulas() {
        Map<Long, Formula> formulas = new HashMap<>();
        base.consultar("SELECT k.id, t.lenguaje, t.texto FROM kpi k JOIN tendencia t ON t.id = k.tendencia",
                r -> formulas.put(r.getLong(1), cuadro.compilar(r.getString(2), r.getString(3))));
        return formulas;
    }

    private static Stream<Nodo> kpis(Nodo vision) {
        return vision.hijos().stream().flatMap(p -> p.hijos().stream()).flatMap(o -> o.hijos().stream());
    }
}
