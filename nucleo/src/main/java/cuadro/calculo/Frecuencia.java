package cuadro.calculo;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

/** Cada cuánto se mide un KPI y en qué columnas se agrupa al mostrarlo. */
public enum Frecuencia {
    DIA, SEMANA, MES, TRIMESTRE, SEMESTRE, ANUAL;

    /** Primer día del periodo que contiene la fecha. Las semanas empiezan los días 1, 8, 15 y 22, como en bamboobsc. */
    public LocalDate inicio(LocalDate f) {
        return switch (this) {
            case DIA -> f;
            case SEMANA -> f.withDayOfMonth(Math.min((f.getDayOfMonth() - 1) / 7, 3) * 7 + 1);
            case MES -> f.withDayOfMonth(1);
            case TRIMESTRE -> LocalDate.of(f.getYear(), (f.getMonthValue() - 1) / 3 * 3 + 1, 1);
            case SEMESTRE -> LocalDate.of(f.getYear(), f.getMonthValue() <= 6 ? 1 : 7, 1);
            case ANUAL -> f.withDayOfYear(1);
        };
    }

    /** Columna del informe. Los datos diarios y semanales se agrupan por meses. */
    public String columna(LocalDate f) {
        return switch (this) {
            case DIA, SEMANA, MES -> "%d-%02d".formatted(f.getYear(), f.getMonthValue());
            case TRIMESTRE -> f.getYear() + "-T" + ((f.getMonthValue() - 1) / 3 + 1);
            case SEMESTRE -> f.getYear() + "-S" + (f.getMonthValue() <= 6 ? 1 : 2);
            case ANUAL -> String.valueOf(f.getYear());
        };
    }

    public int mesesPorColumna() {
        return switch (this) {
            case DIA, SEMANA, MES -> 1;
            case TRIMESTRE -> 3;
            case SEMESTRE -> 6;
            case ANUAL -> 12;
        };
    }

    /** Todas las columnas entre dos fechas, incluidas las que no tengan datos. */
    public List<String> columnas(LocalDate desde, LocalDate hasta) {
        return Stream.iterate(desde.withDayOfMonth(1), f -> !f.isAfter(hasta), f -> f.plusMonths(1))
                .map(this::columna).distinct().toList();
    }
}
