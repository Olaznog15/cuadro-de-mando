package cuadro.seguridad;

import cuadro.util.ErrorUso;
import java.util.Set;

/**
 * Departamentos y empleados que una cuenta puede consultar. Los datos de toda la organización los ve cualquiera.
 *
 * @param todo si no tiene límites; en ese caso, los conjuntos no se miran
 */
public record Vista(boolean todo, Set<Long> departamentos, Set<Long> empleados) {
    public boolean permite(Long departamento, Long empleado) {
        return todo || (departamento == null || departamentos.contains(departamento)) && (empleado == null || empleados.contains(empleado));
    }

    public void comprobar(Long departamento, Long empleado) {
        if (!permite(departamento, empleado)) throw new ErrorUso("Tu cuenta no puede consultar esos datos");
    }
}
