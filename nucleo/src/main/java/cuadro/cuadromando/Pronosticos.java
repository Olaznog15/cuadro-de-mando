package cuadro.cuadromando;

import cuadro.calculo.Arima;
import cuadro.cuadromando.Informe.Nodo;
import cuadro.datos.Base;
import cuadro.util.ErrorUso;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.DoubleStream;

/** Calcula cómo seguirían las puntuaciones a partir de los periodos anteriores. */
public final class Pronosticos {
    /**
     * @param nivel 0 la visión, 1 las perspectivas, 2 los objetivos y 3 los KPI
     * @param reales una puntuación por columna conocida
     * @param futuras vacía si no se puede calcular; el aviso dice por qué
     */
    public record Linea(int nivel, String nombre, List<BigDecimal> reales, List<BigDecimal> futuras, String aviso) {}

    public record Pronostico(List<String> reales, List<String> futuras, List<Linea> lineas) {}

    private record Modelo(Arima arima, int periodos) {}

    private final Base base;
    private final CuadroMando cuadro;

    public Pronosticos(Base base, CuadroMando cuadro) {
        this.base = base;
        this.cuadro = cuadro;
    }

    /** Los periodos se pronostican a partir del último que tiene datos. */
    public Pronostico calcular(long pronostico, long vision, Filtro filtro) {
        return base.transaccion(() -> {
            Modelo modelo = modelo(pronostico);
            Informe informe = cuadro.informe(vision, filtro);
            List<BigDecimal> totales = valores(informe.vision());
            int conocidas = totales.size();
            while (conocidas > 0 && totales.get(conocidas - 1) == null) conocidas--;
            if (conocidas == 0) throw new ErrorUso("No hay puntuaciones en ese periodo");
            int numero = conocidas;
            List<String> columnas = filtro.frecuencia().columnas(filtro.desde(),
                    filtro.hasta().withDayOfMonth(1).plusMonths((long) modelo.periodos() * filtro.frecuencia().mesesPorColumna()));
            List<Linea> lineas = new ArrayList<>();
            recorrer(informe.vision(), 0, (nodo, nivel) -> lineas.add(linea(nodo, nivel, numero, modelo, informe.columnas())));
            return new Pronostico(columnas.subList(0, numero), columnas.subList(numero, numero + modelo.periodos()), lineas);
        });
    }

    private Modelo modelo(long id) {
        return base.consultar("SELECT coeficiente_1, coeficiente_2, coeficiente_3, diferencias, periodos FROM pronostico WHERE id = ?",
                r -> new Modelo(new Arima(new double[] {r.getDouble(1), r.getDouble(2), r.getDouble(3)}, r.getInt(4)), r.getInt(5)), id)
                .stream().findFirst().orElseThrow(() -> new ErrorUso("Esa ficha ya no existe"));
    }

    private static Linea linea(Nodo nodo, int nivel, int conocidas, Modelo modelo, List<String> columnas) {
        List<BigDecimal> reales = valores(nodo).subList(0, conocidas);
        int primera = 0;
        while (primera < conocidas && reales.get(primera) == null) primera++;
        List<BigDecimal> serie = reales.subList(primera, conocidas);
        int hueco = serie.indexOf(null);
        String aviso = hueco >= 0 ? "Falta la puntuación de " + columnas.get(primera + hueco)
                : serie.size() <= modelo.arima().diferencias() ? "Hacen falta al menos " + (modelo.arima().diferencias() + 1) + " periodos con datos" : "";
        List<BigDecimal> futuras = !aviso.isEmpty() ? List.of()
                : DoubleStream.of(modelo.arima().pronosticar(serie.stream().mapToDouble(BigDecimal::doubleValue).toArray(), modelo.periodos()))
                       .mapToObj(v -> BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP)).toList();
        return new Linea(nivel, nodo.nombre(), reales, futuras, aviso);
    }

    private static List<BigDecimal> valores(Nodo nodo) {
        List<BigDecimal> valores = new ArrayList<>();
        for (var p : nodo.periodos().values())
            valores.add(p.puntuacion().tieneValor() ? p.puntuacion().valor().setScale(2, RoundingMode.HALF_UP) : null);
        return valores;
    }

    private static void recorrer(Nodo nodo, int nivel, java.util.function.ObjIntConsumer<Nodo> visita) {
        visita.accept(nodo, nivel);
        nodo.hijos().forEach(h -> recorrer(h, nivel + 1, visita));
    }
}
