package cuadro.programas;

import cuadro.calculo.ErrorFormula;
import cuadro.calculo.Expresion;
import cuadro.calculo.Formula;
import cuadro.calculo.Medicion;
import cuadro.datos.Base;
import cuadro.programas.Interprete.Acceso;
import cuadro.programas.Interprete.Resultado;
import cuadro.util.ErrorUso;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Fórmulas, formas de resumir y programas que se hacen al guardar. */
public final class Programas {
    /** Cuenta de quien está usando la aplicación en este momento. */
    public static final ScopedValue<String> USUARIO = ScopedValue.newInstance();

    private record Programa(String nombre, Lenguaje lenguaje, String texto) {}

    private final Base base;
    private final Interprete interprete;

    public Programas(Base base, Interprete interprete) {
        this.base = base;
        this.interprete = interprete;
    }

    public void comprobar(Lenguaje lenguaje, String texto) {
        if (lenguaje == Lenguaje.SIMPLE) new Expresion(texto);
        else interprete.comprobar(lenguaje, texto);
    }

    /** Para probar un texto antes de guardarlo. */
    public Resultado probar(Lenguaje lenguaje, String texto, Map<String, Object> variables) {
        if (lenguaje != Lenguaje.SIMPLE) return interprete.ejecutar(lenguaje, texto, variables, Acceso.LECTURA);
        Map<String, BigDecimal> numeros = new HashMap<>();
        variables.forEach((nombre, v) -> {
            if (v instanceof BigDecimal n) numeros.put(nombre, n);
        });
        return new Resultado(new Expresion(texto).evaluar(numeros), variables, "");
    }

    /**
     * Una fórmula mal escrita no lanza nada hasta que se usa, para que solo falle lo que depende de ella.
     *
     * @param fijas variables que no cambian de una medición a otra; las fórmulas simples no las ven
     */
    public Formula formula(Lenguaje lenguaje, String texto, Map<String, ?> fijas) {
        if (lenguaje != Lenguaje.SIMPLE) return variables -> {
            Map<String, Object> todas = new HashMap<>(fijas);
            todas.putAll(variables);
            return numero(interprete.ejecutar(lenguaje, texto, todas, Acceso.NINGUNO).valor());
        };
        try {
            return new Expresion(texto);
        } catch (ErrorFormula e) {
            return _ -> {
                throw e;
            };
        }
    }

    /**
     * Resume varias mediciones en un número.
     *
     * @param valores lo que da la fórmula con cada medición que se ha podido calcular
     */
    public BigDecimal resumir(Lenguaje lenguaje, String texto, List<BigDecimal> valores, List<Medicion> mediciones, Map<String, ?> fijas) {
        Map<String, Object> variables = new HashMap<>(fijas);
        variables.put("valores", valores);
        variables.put("mediciones", mediciones);
        return numero(interprete.ejecutar(lenguaje, texto, variables, Acceso.NINGUNO).valor());
    }

    /**
     * Hace los programas previstos para un momento. Si uno falla, no se guarda nada.
     *
     * @param momento ANTES o DESPUES
     * @return los valores, con los cambios que hayan hecho
     */
    public Map<String, Object> alGuardar(String momento, String sobre, Map<String, Object> valores) {
        Map<String, Object> actuales = valores;
        for (Programa p : base.consultar("SELECT nombre, lenguaje, texto FROM programa WHERE momento = ? AND sobre = ? ORDER BY codigo",
                r -> new Programa(r.getString(1), Lenguaje.valueOf(r.getString(2)), r.getString(3)), momento, sobre)) {
            try {
                Resultado r = interprete.ejecutar(p.lenguaje(), p.texto(), Map.of("valores", actuales, "usuario", USUARIO.orElse("")), Acceso.LECTURA);
                if (r.variables().get("valores") instanceof Map<?, ?> m) actuales = textual(m);
            } catch (ErrorFormula e) {
                throw new ErrorUso("El programa «" + p.nombre() + "» no permite guardar. " + e.getMessage());
            }
        }
        return actuales;
    }

    private static Map<String, Object> textual(Map<?, ?> mapa) {
        Map<String, Object> m = new HashMap<>();
        mapa.forEach((k, v) -> m.put(k.toString(), v));
        return m;
    }

    private static BigDecimal numero(Object valor) {
        if (valor instanceof BigDecimal n) return n;
        if (valor instanceof Boolean b) return b ? BigDecimal.ONE : BigDecimal.ZERO;
        throw new ErrorFormula("El código no devuelve un número");
    }
}
