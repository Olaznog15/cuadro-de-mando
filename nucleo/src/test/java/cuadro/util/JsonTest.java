package cuadro.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JsonTest {
    @Test
    void idaYVuelta() {
        String texto = "{\"a\":[1,2.5,true,null],\"b\":\"ñ \\\"x\\\" \\\\\",\"c\":{}}";
        assertEquals(texto, Json.escribir(Json.leer(texto)));
        assertEquals("\"\\u000a\"", Json.escribir(Json.leer("\"\\n\"")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "[1,]", "{\"a\"}", "\"x", "1 2", "1e999999", "\"\\u00zz\"", "nul"})
    void rechazaLoMalEscrito(String texto) {
        assertThrows(IllegalArgumentException.class, () -> Json.leer(texto));
    }

    @Test
    void limitaElAnidamiento() {
        assertThrows(IllegalArgumentException.class, () -> Json.leer("[".repeat(10_000)));
    }
}
