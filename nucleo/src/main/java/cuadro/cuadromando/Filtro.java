package cuadro.cuadromando;

import cuadro.calculo.Frecuencia;
import cuadro.util.ErrorUso;
import java.time.LocalDate;

/** Qué datos entran en el informe. Sin departamento ni empleado, son los de toda la organización. */
public record Filtro(Frecuencia frecuencia, LocalDate desde, LocalDate hasta, Long departamento, Long empleado) {
    private static final int ANIOS_MAXIMOS = 30;

    public Filtro {
        if (hasta.isBefore(desde)) throw new ErrorUso("La fecha final es anterior a la inicial");
        if (hasta.isAfter(desde.plusYears(ANIOS_MAXIMOS)))
            throw new ErrorUso("El periodo no puede superar " + ANIOS_MAXIMOS + " años");
        if (departamento != null && empleado != null)
            throw new ErrorUso("Elige un departamento o un empleado, no los dos");
    }
}
