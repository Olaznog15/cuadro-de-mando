package cuadro.util;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Lectura y escritura de JSON con tipos de Java: Map, List, String, BigDecimal, Boolean y null. */
public final class Json {
    private static final int PROFUNDIDAD_MAXIMA = 50;
    private final String texto;
    private int i;
    private int profundidad;

    private Json(String texto) {
        this.texto = texto;
    }

    public static Object leer(String texto) {
        Json lector = new Json(texto);
        Object valor = lector.valor();
        lector.espacios();
        if (lector.i < texto.length()) throw lector.error();
        return valor;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> leerObjeto(String texto) {
        if (leer(texto) instanceof Map<?, ?> mapa) return (Map<String, Object>) mapa;
        throw new IllegalArgumentException("Se esperaba un objeto JSON");
    }

    public static String escribir(Object valor) {
        StringBuilder s = new StringBuilder();
        escribir(valor, s);
        return s.toString();
    }

    private static void escribir(Object valor, StringBuilder s) {
        switch (valor) {
            case null -> s.append("null");
            case BigDecimal n -> s.append(n.stripTrailingZeros().toPlainString());
            case Integer _, Long _, Boolean _ -> s.append(valor);
            case Map<?, ?> mapa -> {
                s.append('{');
                String separador = "";
                for (var e : mapa.entrySet()) {
                    s.append(separador);
                    cadena(e.getKey().toString(), s);
                    s.append(':');
                    escribir(e.getValue(), s);
                    separador = ",";
                }
                s.append('}');
            }
            case Iterable<?> lista -> {
                s.append('[');
                String separador = "";
                for (Object e : lista) {
                    s.append(separador);
                    escribir(e, s);
                    separador = ",";
                }
                s.append(']');
            }
            case Record r -> escribir(campos(r), s);
            default -> cadena(valor.toString(), s);
        }
    }

    private static Map<String, Object> campos(Record r) {
        Map<String, Object> campos = new LinkedHashMap<>();
        try {
            for (var c : r.getClass().getRecordComponents()) {
                c.getAccessor().setAccessible(true);
                campos.put(c.getName(), c.getAccessor().invoke(r));
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return campos;
    }

    private static void cadena(String texto, StringBuilder s) {
        s.append('"');
        for (char c : texto.toCharArray()) {
            if (c == '"' || c == '\\') s.append('\\').append(c);
            else if (c < 0x20 || c == 0x2028 || c == 0x2029) s.append("\\u%04x".formatted((int) c));
            else s.append(c);
        }
        s.append('"');
    }

    private Object valor() {
        espacios();
        if (i >= texto.length()) throw error();
        char c = texto.charAt(i);
        if (c == '{' || c == '[') {
            if (++profundidad > PROFUNDIDAD_MAXIMA) throw error();
            Object dentro = c == '{' ? objeto() : lista();
            profundidad--;
            return dentro;
        }
        if (c == '"') return cadena();
        if (literal("true")) return true;
        if (literal("false")) return false;
        if (literal("null")) return null;
        return numero();
    }

    private Map<String, Object> objeto() {
        Map<String, Object> mapa = new LinkedHashMap<>();
        i++;
        if (sigue('}')) return mapa;
        do {
            espacios();
            if (i >= texto.length() || texto.charAt(i) != '"') throw error();
            String clave = cadena();
            if (!sigue(':')) throw error();
            mapa.put(clave, valor());
        } while (sigue(','));
        if (!sigue('}')) throw error();
        return mapa;
    }

    private List<Object> lista() {
        List<Object> lista = new ArrayList<>();
        i++;
        if (sigue(']')) return lista;
        do lista.add(valor()); while (sigue(','));
        if (!sigue(']')) throw error();
        return lista;
    }

    private String cadena() {
        StringBuilder s = new StringBuilder();
        i++;
        while (i < texto.length()) {
            char c = texto.charAt(i++);
            if (c == '"') return s.toString();
            if (c < 0x20) throw error();
            if (c != '\\') {
                s.append(c);
                continue;
            }
            if (i >= texto.length()) throw error();
            char escape = texto.charAt(i++);
            switch (escape) {
                case '"', '\\', '/' -> s.append(escape);
                case 'b' -> s.append('\b');
                case 'f' -> s.append('\f');
                case 'n' -> s.append('\n');
                case 'r' -> s.append('\r');
                case 't' -> s.append('\t');
                case 'u' -> {
                    if (i + 4 > texto.length()) throw error();
                    try {
                        s.append((char) Integer.parseInt(texto, i, i + 4, 16));
                    } catch (NumberFormatException e) {
                        throw error();
                    }
                    i += 4;
                }
                default -> throw error();
            }
        }
        throw error();
    }

    private BigDecimal numero() {
        int inicio = i;
        while (i < texto.length() && "+-0123456789.eE".indexOf(texto.charAt(i)) >= 0) i++;
        try {
            BigDecimal n = new BigDecimal(texto.substring(inicio, i));
            if (Math.abs((long) n.scale()) > 100 || n.precision() > 100) throw error();
            return n;
        } catch (NumberFormatException e) {
            throw error();
        }
    }

    private boolean literal(String palabra) {
        if (!texto.startsWith(palabra, i)) return false;
        i += palabra.length();
        return true;
    }

    private boolean sigue(char c) {
        espacios();
        if (i >= texto.length() || texto.charAt(i) != c) return false;
        i++;
        return true;
    }

    private void espacios() {
        while (i < texto.length() && " \t\r\n".indexOf(texto.charAt(i)) >= 0) i++;
    }

    private IllegalArgumentException error() {
        return new IllegalArgumentException("JSON mal escrito en la posición " + (i + 1));
    }
}
