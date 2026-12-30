package cuadro.datos;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BaseTest {
    @Test
    void actualizaUnaBaseAntiguaSinPerderDatos(@TempDir Path carpeta) throws Exception {
        Path archivo = carpeta.resolve("antigua.db");
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + archivo); var s = c.createStatement()) {
            s.executeUpdate(Base.leerRecurso("/esquema/001.sql"));
            s.executeUpdate("INSERT INTO departamento (id, codigo, nombre, superior) VALUES (1, 'A', 'A', NULL), (2, 'B', 'B', 1)");
            s.executeUpdate("PRAGMA user_version = 1");
        }
        try (Base base = new Base(archivo)) {
            assertEquals(List.of("2>1"), base.consultar("SELECT departamento || '>' || superior FROM departamento_superior", r -> r.getString(1)));
            assertEquals(2, base.consultar("SELECT count(*) FROM departamento", r -> r.getInt(1)).getFirst());
            assertEquals(List.of("ok"), base.consultar("PRAGMA integrity_check", r -> r.getString(1)));
        }
    }
}
