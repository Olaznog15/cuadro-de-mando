package cuadro.codigo;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;

/** De dónde salen las conexiones a los datos. */
interface Origen {
    Connection abrir() throws SQLException;

    /** Mondrian pide un DataSource, pero solo usa getConnection. */
    default DataSource comoFuente() {
        return (DataSource) Proxy.newProxyInstance(Origen.class.getClassLoader(), new Class<?>[] {DataSource.class}, (este, metodo, valores) -> switch (metodo.getName()) {
            case "getConnection" -> abrir();
            case "hashCode" -> System.identityHashCode(este);
            case "equals" -> este == valores[0];
            case "toString" -> "origen";
            default -> throw new UnsupportedOperationException(metodo.getName());
        });
    }
}
