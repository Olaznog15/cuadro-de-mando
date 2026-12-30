package cuadro.util;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Lee y escribe CSV. Escribe con punto y coma y marca de UTF-8, para que Excel lo abra bien. */
public final class TextoCsv {
    private static final String MARCA = "\uFEFF";

    private TextoCsv() {}

    public static String escribir(List<List<String>> filas) {
        return MARCA + filas.stream().map(f -> f.stream().map(TextoCsv::celda).collect(Collectors.joining(";")) + "\r\n").collect(Collectors.joining());
    }

    /** El separador es el que aparezca primero en los títulos: punto y coma, coma o tabulador. Las líneas vacías se saltan. */
    public static List<List<String>> leer(String texto) {
        String csv = texto.startsWith(MARCA) ? texto.substring(1) : texto;
        char separador = csv.chars().filter(c -> c == ';' || c == ',' || c == '\t' || c == '\n').mapToObj(c -> (char) c)
                .filter(c -> c != '\n').findFirst().orElse(';');
        List<List<String>> filas = new ArrayList<>();
        List<String> fila = new ArrayList<>();
        StringBuilder celda = new StringBuilder();
        boolean comillas = false;
        for (int i = 0; i <= csv.length(); i++) {
            char c = i < csv.length() ? csv.charAt(i) : '\n';
            if (comillas && i < csv.length()) {
                if (c != '"') celda.append(c);
                else if (i + 1 < csv.length() && csv.charAt(i + 1) == '"') celda.append(csv.charAt(++i));
                else comillas = false;
            } else if (c == '"' && celda.isEmpty()) {
                comillas = true;
            } else if (c == separador || c == '\n') {
                fila.add(celda.toString());
                celda.setLength(0);
                if (c == '\n') {
                    if (fila.stream().anyMatch(x -> !x.isBlank())) filas.add(fila);
                    fila = new ArrayList<>();
                }
            } else if (c != '\r') {
                celda.append(c);
            }
        }
        if (comillas) throw new ErrorUso("El archivo tiene unas comillas sin cerrar");
        return filas;
    }

    private static String celda(String texto) {
        return texto.matches("(?s).*[;,\"\\r\\n\\t].*") ? '"' + texto.replace("\"", "\"\"") + '"' : texto;
    }
}
