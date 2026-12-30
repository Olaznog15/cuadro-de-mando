package cuadro.calculo;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Valor objetivo y valor real de un KPI en el periodo que empieza en {@code fecha}. */
public record Medicion(LocalDate fecha, BigDecimal objetivo, BigDecimal real) {}
