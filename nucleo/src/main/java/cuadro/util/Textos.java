package cuadro.util;

import cuadro.datos.Base;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Traduce los mensajes que el programa escribe en español. En el catálogo de cada idioma, {0}, {1}... son las partes que cambian.
 *
 * <p>La interfaz hace lo mismo en idioma.js con los mensajes que recibe.
 */
public final class Textos {
    private record Plantilla(Pattern patron, String traduccion) {}

    public static final Textos ESPANOL = new Textos(Map.of());

    private final Map<String, Object> catalogo;
    private final List<Plantilla> plantillas = new ArrayList<>();

    public Textos(Map<String, Object> catalogo) {
        this.catalogo = catalogo;
        // Las más largas primero, porque son las más concretas.
        catalogo.keySet().stream().filter(c -> c.contains("{0}")).sorted(Comparator.comparingInt(String::length).reversed()).forEach(c -> plantillas
                .add(new Plantilla(Pattern.compile(Pattern.quote(c).replaceAll("\\{\\d}", "\\\\E(.*)\\\\Q"), Pattern.DOTALL), catalogo.get(c).toString())));
    }

    /** @param idioma «es», «pt-BR»...; si no hay catálogo, se queda en español */
    public static Textos leer(String idioma) {
        String ruta = "/web/textos/" + idioma + ".json";
        return Textos.class.getResource(ruta) == null ? ESPANOL : new Textos(Json.leerObjeto(Base.leerRecurso(ruta)));
    }

    public String traducir(String mensaje) {
        if (catalogo.get(mensaje) instanceof String s) return s;
        for (Plantilla p : plantillas) {
            Matcher m = p.patron().matcher(mensaje);
            if (!m.matches()) continue;
            String texto = p.traduccion();
            for (int i = 0; i < m.groupCount(); i++) texto = texto.replace("{" + i + "}", traducir(m.group(i + 1)));
            return texto;
        }
        return mensaje;
    }
}
