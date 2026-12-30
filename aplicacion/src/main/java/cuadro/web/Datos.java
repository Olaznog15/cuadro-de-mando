package cuadro.web;

import cuadro.util.ErrorUso;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

/** Datos recibidos en una petición, comprobados al leerlos. */
record Datos(Map<String, Object> valores) {
    private static final int CIFRAS_MAXIMAS = 30;

    String texto(String nombre) {
        if (valores.get(nombre) instanceof String s && !s.isBlank()) return s;
        throw falta(nombre);
    }

    /** Texto opcional, vacío si no viene. */
    String textoLibre(String nombre, int maximo) {
        String s = valores.get(nombre) instanceof String t ? t.strip() : "";
        if (s.length() > maximo) throw new ErrorUso("«" + nombre + "» admite como mucho " + maximo + " caracteres");
        return s;
    }

    BigDecimal numeroOpcional(String nombre) {
        Object v = valores.get(nombre);
        return v == null || v.equals("") ? null : numero(nombre);
    }

    @SuppressWarnings("unchecked")
    Datos dentro(String nombre) {
        if (valores.get(nombre) instanceof Map<?, ?> mapa) return new Datos((Map<String, Object>) mapa);
        throw falta(nombre);
    }

    /** Lista de objetos. */
    @SuppressWarnings("unchecked")
    List<Datos> grupos(String nombre) {
        return lista(nombre).stream().map(v -> {
            if (v instanceof Map<?, ?> mapa) return new Datos((Map<String, Object>) mapa);
            throw falta(nombre);
        }).toList();
    }

    List<?> lista(String nombre) {
        if (valores.get(nombre) instanceof List<?> lista) return lista;
        throw falta(nombre);
    }

    boolean si(String nombre) {
        return Boolean.TRUE.equals(valores.get(nombre));
    }

    long id(String nombre) {
        Long id = idOpcional(nombre);
        if (id == null) throw falta(nombre);
        return id;
    }

    Long idOpcional(String nombre) {
        Object v = valores.get(nombre);
        return v == null || v.equals("") ? null : id(nombre, v);
    }

    List<Long> ids(String nombre) {
        return lista(nombre).stream().map(v -> id(nombre, v)).toList();
    }

    /** Acepta coma o punto como separador de decimales. */
    BigDecimal numero(String nombre) {
        Object v = valores.get(nombre);
        if (v == null || v.equals("")) throw falta(nombre);
        String texto = v.toString().strip().replace(',', '.');
        if (!texto.matches("-?\\d+(\\.\\d+)?") || texto.length() > CIFRAS_MAXIMAS)
            throw new ErrorUso("Número no válido en «" + nombre + "»");
        return new BigDecimal(texto);
    }

    LocalDate fecha(String nombre) {
        try {
            LocalDate f = LocalDate.parse(texto(nombre));
            if (f.getYear() >= 1900 && f.getYear() <= 2200) return f;
        } catch (DateTimeParseException e) {
            // se avisa abajo
        }
        throw new ErrorUso("Fecha no válida en «" + nombre + "»");
    }

    LocalTime hora(String nombre) {
        try {
            return LocalTime.parse(texto(nombre)).truncatedTo(ChronoUnit.MINUTES);
        } catch (DateTimeParseException e) {
            throw new ErrorUso("Hora no válida en «" + nombre + "»");
        }
    }

    int entero(String nombre) {
        try {
            return numero(nombre).intValueExact();
        } catch (ArithmeticException e) {
            throw new ErrorUso("Número no válido en «" + nombre + "»");
        }
    }

    Integer enteroOpcional(String nombre) {
        return numeroOpcional(nombre) == null ? null : entero(nombre);
    }

    <T extends Enum<T>> T opcionOpcional(String nombre, Class<T> tipo) {
        return textoLibre(nombre, 50).isEmpty() ? null : opcion(nombre, tipo);
    }

    <T extends Enum<T>> T opcion(String nombre, Class<T> tipo) {
        try {
            return Enum.valueOf(tipo, texto(nombre));
        } catch (IllegalArgumentException e) {
            throw new ErrorUso("Opción no válida en «" + nombre + "»");
        }
    }

    static long id(String nombre, Object valor) {
        try {
            return new BigDecimal(valor.toString()).longValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            throw new ErrorUso("Valor no válido en «" + nombre + "»");
        }
    }

    private static ErrorUso falta(String nombre) {
        return new ErrorUso("Falta «" + nombre + "»");
    }
}
