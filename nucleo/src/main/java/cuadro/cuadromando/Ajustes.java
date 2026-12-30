package cuadro.cuadromando;

import cuadro.datos.Base;
import cuadro.util.ErrorUso;
import cuadro.util.Textos;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Colores de las puntuaciones y textos que cada organización adapta en sus informes. */
public final class Ajustes {
    /** Los títulos vacíos usan el texto normal de la interfaz. */
    public enum Ajuste {
        TITULO_PERSPECTIVA(""), TITULO_OBJETIVO(""), TITULO_KPI(""), TITULO_PUNTUACION(""), TITULO_PESO(""), TITULO_MAXIMO(""),
        TITULO_META(""), TITULO_MINIMO(""), TITULO_CRITERIO(""), TITULO_CALCULO(""), TITULO_UNIDAD(""), TITULO_FORMULA(""),
        TITULO_DEPARTAMENTO(""), TITULO_EMPLEADO(""),
        CABECERA_FONDO("#ffffff"), CABECERA_TEXTO("#56676d"),
        NIVELES_PERSONAL("Nivel A (500 o más)   Nivel B (300 o más)\nNivel C (200 o más)   Nivel D (menos de 200)"),
        DIAS_HISTORICO("365"),
        /** Vacía para la de costumbre. */
        CARPETA_COPIAS(""),
        /** HTML que rodea a cada correo. Admite ${titulo}, ${mensaje} y ${fecha}. */
        PLANTILLA_CORREO("${mensaje}"),
        /** El de los correos. En la interfaz lo elige cada persona. */
        IDIOMA("es");

        final String inicial;

        Ajuste(String inicial) {
            this.inicial = inicial;
        }
    }

    /** @param desde puntuación entera a partir de la que se usa */
    public record Tramo(int desde, String texto, String fondo) {}

    private static final String COLOR = "#[0-9a-fA-F]{6}";
    private static final int DIAS_MINIMOS = 31;
    private static final int DIAS_MAXIMOS = 3650;

    private final Base base;

    public Ajustes(Base base) {
        this.base = base;
    }

    public Map<Ajuste, String> leer() {
        Map<Ajuste, String> valores = new EnumMap<>(Ajuste.class);
        for (Ajuste a : Ajuste.values()) valores.put(a, a.inicial);
        base.consultar("SELECT clave, valor FROM ajuste", r -> valores.put(Ajuste.valueOf(r.getString(1)), r.getString(2)));
        return valores;
    }

    public int diasHistorico() {
        return Integer.parseInt(leer().get(Ajuste.DIAS_HISTORICO));
    }

    public Textos textos() {
        return Textos.leer(leer().get(Ajuste.IDIOMA));
    }

    public void guardar(Map<Ajuste, String> valores) {
        valores.forEach(Ajustes::comprobar);
        base.transaccion(() -> {
            valores.forEach((a, v) -> {
                base.ejecutar("DELETE FROM ajuste WHERE clave = ?", a);
                if (!v.equals(a.inicial)) base.ejecutar("INSERT INTO ajuste (clave, valor) VALUES (?, ?)", a, v);
            });
            return null;
        });
    }

    public List<Tramo> colores() {
        return base.consultar("SELECT desde, texto, fondo FROM color ORDER BY desde", r -> new Tramo(r.getInt(1), r.getString(2), r.getString(3)));
    }

    /** Sustituye todos los tramos. Las puntuaciones menores que el primero usan su color. */
    public void guardarColores(List<Tramo> tramos) {
        if (tramos.isEmpty()) throw new ErrorUso("Tiene que quedar al menos un color");
        if (tramos.stream().map(Tramo::desde).distinct().count() < tramos.size())
            throw new ErrorUso("Hay dos colores que empiezan en la misma puntuación");
        for (Tramo t : tramos) if (!t.texto().matches(COLOR) || !t.fondo().matches(COLOR)) throw new ErrorUso("Color no válido");
        base.transaccion(() -> {
            base.ejecutar("DELETE FROM color");
            tramos.forEach(t -> base.ejecutar("INSERT INTO color (desde, texto, fondo) VALUES (?, ?, ?)", t.desde(), t.texto(), t.fondo()));
            return null;
        });
    }

    private static void comprobar(Ajuste ajuste, String valor) {
        switch (ajuste) {
            case CABECERA_FONDO, CABECERA_TEXTO -> {
                if (!valor.matches(COLOR)) throw new ErrorUso("Color no válido");
            }
            case DIAS_HISTORICO -> {
                if (!valor.matches("\\d{1,4}") || Integer.parseInt(valor) < DIAS_MINIMOS || Integer.parseInt(valor) > DIAS_MAXIMOS)
                    throw new ErrorUso("Los días del histórico tienen que estar entre " + DIAS_MINIMOS + " y " + DIAS_MAXIMOS);
            }
            case IDIOMA -> {
                if (!valor.matches("[a-z]{2}(-[A-Z]{2})?")) throw new ErrorUso("Idioma no válido");
            }
            case CARPETA_COPIAS -> {
                if (!valor.isEmpty() && !new java.io.File(valor).isAbsolute()) throw new ErrorUso("La carpeta de las copias tiene que ser una ruta completa");
            }
            case PLANTILLA_CORREO -> {
                if (!valor.contains("${mensaje}")) throw new ErrorUso("El diseño de los correos tiene que llevar ${mensaje}");
            }
            default -> { }
        }
    }
}
