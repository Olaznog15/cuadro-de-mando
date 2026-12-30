package cuadro.calculo;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Puntuación de los KPI y de los niveles que los agrupan. No guarda estado. */
public final class Calculadora {
    /** Un elemento con su peso dentro del nivel superior. */
    public record Parte(BigDecimal peso, Puntuacion puntuacion) {}

    private Calculadora() {}

    /** Las mediciones que fallan se apartan y dejan un aviso; si fallan todas, el resultado es un error. */
    public static Puntuacion kpi(Formula formula, Agregacion agregacion, List<Medicion> mediciones) {
        return kpi(formula, agregacion.usaFormula(), mediciones, agregacion::aplicar);
    }

    /** @param resumir recibe los valores que se han podido calcular, al menos uno */
    public static Puntuacion kpi(Formula formula, boolean usaFormula, List<Medicion> mediciones, Function<List<BigDecimal>, BigDecimal> resumir) {
        if (mediciones.isEmpty()) return Puntuacion.sinDatos();
        if (!usaFormula) return Puntuacion.correcta(BigDecimal.valueOf(mediciones.size()), Puntuacion.CIEN, List.of());
        List<BigDecimal> valores = new ArrayList<>();
        Set<String> avisos = new LinkedHashSet<>();
        for (Medicion m : mediciones) {
            try {
                valores.add(formula.evaluar(Map.of("target", m.objetivo(), "actual", m.real())));
            } catch (ErrorFormula e) {
                avisos.add(m.fecha() + ": " + e.getMessage());
            }
        }
        if (valores.isEmpty()) return Puntuacion.error(List.copyOf(avisos));
        try {
            return Puntuacion.correcta(resumir.apply(valores), porcentaje(valores.size(), mediciones.size()), List.copyOf(avisos));
        } catch (ErrorFormula e) {
            avisos.add(e.getMessage());
            return Puntuacion.error(List.copyOf(avisos));
        }
    }

    /**
     * Media ponderada de las partes que tienen valor. Las que no lo tienen no cuentan como 0: su peso se
     * reparte entre las demás y la cobertura indica cuánto peso tenía datos.
     */
    public static Puntuacion ponderar(List<Parte> partes) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal conDatos = BigDecimal.ZERO;
        BigDecimal cubierto = BigDecimal.ZERO;
        BigDecimal suma = BigDecimal.ZERO;
        boolean hayError = false;
        for (Parte p : partes) {
            total = total.add(p.peso());
            hayError |= p.puntuacion().estado() == Puntuacion.Estado.ERROR;
            if (!p.puntuacion().tieneValor()) continue;
            conDatos = conDatos.add(p.peso());
            cubierto = cubierto.add(p.peso().multiply(p.puntuacion().cobertura()));
            suma = suma.add(p.puntuacion().valor().multiply(p.peso(), Expresion.PRECISION), Expresion.PRECISION);
        }
        if (conDatos.signum() == 0)
            return hayError ? Puntuacion.error(List.of("Ningún elemento se ha podido calcular")) : Puntuacion.sinDatos();
        return Puntuacion.correcta(suma.divide(conDatos, Expresion.PRECISION),
                cubierto.divide(total, Expresion.PRECISION),
                hayError ? List.of("Hay elementos con error") : List.of());
    }

    /** Variación en porcentaje entre dos periodos. Vacía si falta un valor o el anterior es 0. */
    public static java.util.Optional<BigDecimal> variacion(BigDecimal actual, BigDecimal anterior) {
        if (actual == null || anterior == null || anterior.signum() == 0) return java.util.Optional.empty();
        return java.util.Optional.of(actual.subtract(anterior).multiply(Puntuacion.CIEN)
                .divide(anterior.abs(), Expresion.PRECISION));
    }

    /**
     * Cambio entre dos periodos según la fórmula de tendencia, que recibe «actual» y «anterior». También admite los
     * nombres de bamboobsc, «cv» y «pv».
     *
     * @param formula null para usar la variación en porcentaje
     */
    public static Puntuacion cambio(Formula formula, Puntuacion actual, Puntuacion anterior) {
        if (!actual.tieneValor() || !anterior.tieneValor()) return Puntuacion.sinDatos();
        BigDecimal a = actual.valor();
        BigDecimal b = anterior.valor();
        if (formula == null)
            return variacion(a, b).map(v -> Puntuacion.correcta(v, Puntuacion.CIEN, List.of()))
                    .orElseGet(() -> Puntuacion.error(List.of("El valor anterior es 0")));
        try {
            return Puntuacion.correcta(formula.evaluar(Map.of("actual", a, "anterior", b, "cv", a, "pv", b)), Puntuacion.CIEN, List.of());
        } catch (ErrorFormula e) {
            return Puntuacion.error(List.of(e.getMessage()));
        }
    }

    private static BigDecimal porcentaje(int parte, int total) {
        return BigDecimal.valueOf(parte * 100L).divide(BigDecimal.valueOf(total), Expresion.PRECISION);
    }
}
