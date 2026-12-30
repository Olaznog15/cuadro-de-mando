package cuadro.calculo;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Fórmula simple: operaciones, comparaciones y unas pocas funciones. No puede ejecutar código.
 *
 * <pre>si(target = 0, no_calculable("sin objetivo"), actual / target * 100)</pre>
 *
 * Operadores: + - * / (también × ÷), = != &lt; &lt;= &gt; &gt;=, y, o, no.
 * Funciones: si, abs, max, min, raiz, redondear, no_calculable.
 * Una condición vale 1 si se cumple y 0 si no.
 */
public final class Expresion implements Formula {
    static final MathContext PRECISION = MathContext.DECIMAL64;
    private static final int LONGITUD_MAXIMA = 10_000;
    private static final int PROFUNDIDAD_MAXIMA = 100;

    private final String texto;
    private final Formula raiz;
    private int posicion;
    private int profundidad;

    public Expresion(String texto) {
        if (texto == null || texto.isBlank()) throw new ErrorFormula("La fórmula está vacía");
        if (texto.length() > LONGITUD_MAXIMA) throw new ErrorFormula("La fórmula es demasiado larga");
        this.texto = texto;
        this.raiz = disyuncion();
        saltarEspacios();
        if (posicion < texto.length()) throw error("Texto inesperado");
    }

    @Override
    public BigDecimal evaluar(Map<String, BigDecimal> variables) {
        try {
            return raiz.evaluar(variables);
        } catch (ArithmeticException e) {
            throw new ErrorFormula("Resultado fuera de rango");
        }
    }

    private Formula disyuncion() {
        Formula izquierda = conjuncion();
        while (palabra("o", "or") || simbolo("||")) {
            Formula a = izquierda;
            Formula b = conjuncion();
            izquierda = v -> logico(cierto(a.evaluar(v)) || cierto(b.evaluar(v)));
        }
        return izquierda;
    }

    private Formula conjuncion() {
        Formula izquierda = comparacion();
        while (palabra("y", "and") || simbolo("&&")) {
            Formula a = izquierda;
            Formula b = comparacion();
            izquierda = v -> logico(cierto(a.evaluar(v)) && cierto(b.evaluar(v)));
        }
        return izquierda;
    }

    private Formula comparacion() {
        if (palabra("no", "not")) {
            Formula a = anidar(this::comparacion);
            return v -> logico(!cierto(a.evaluar(v)));
        }
        Formula a = suma();
        String operador = primerSimbolo("<=", ">=", "!=", "<>", "==", "<", ">", "=");
        if (operador == null) return a;
        Formula b = suma();
        return v -> {
            int orden = a.evaluar(v).compareTo(b.evaluar(v));
            return logico(switch (operador) {
                case "<=" -> orden <= 0;
                case ">=" -> orden >= 0;
                case "<" -> orden < 0;
                case ">" -> orden > 0;
                case "!=", "<>" -> orden != 0;
                default -> orden == 0;
            });
        };
    }

    private Formula suma() {
        Formula izquierda = producto();
        String operador;
        while ((operador = primerSimbolo("+", "-")) != null) {
            Formula a = izquierda;
            Formula b = producto();
            izquierda = operador.equals("+")
                    ? v -> a.evaluar(v).add(b.evaluar(v), PRECISION)
                    : v -> a.evaluar(v).subtract(b.evaluar(v), PRECISION);
        }
        return izquierda;
    }

    private Formula producto() {
        Formula izquierda = signo();
        String operador;
        while ((operador = primerSimbolo("*", "×", "/", "÷")) != null) {
            Formula a = izquierda;
            Formula b = signo();
            izquierda = operador.equals("*") || operador.equals("×")
                    ? v -> a.evaluar(v).multiply(b.evaluar(v), PRECISION)
                    : v -> dividir(a.evaluar(v), b.evaluar(v));
        }
        return izquierda;
    }

    private Formula signo() {
        if (simbolo("-")) {
            Formula a = anidar(this::signo);
            return v -> a.evaluar(v).negate();
        }
        return elemento();
    }

    private Formula elemento() {
        if (simbolo("(")) {
            Formula dentro = anidar(this::disyuncion);
            exigir(")");
            return dentro;
        }
        saltarEspacios();
        if (posicion >= texto.length()) throw error("Falta un valor");
        char c = texto.charAt(posicion);
        if (Character.isDigit(c) || c == '.') return numero();
        if (Character.isLetter(c) || c == '_') {
            String nombre = leerNombre();
            return simbolo("(") ? funcion(nombre.toLowerCase(Locale.ROOT)) : variable(nombre);
        }
        throw error("Símbolo no admitido");
    }

    private Formula numero() {
        int inicio = posicion;
        while (posicion < texto.length()
                && (Character.isDigit(texto.charAt(posicion)) || texto.charAt(posicion) == '.')) posicion++;
        try {
            BigDecimal valor = new BigDecimal(texto.substring(inicio, posicion));
            return v -> valor;
        } catch (NumberFormatException e) {
            throw error("Número mal escrito");
        }
    }

    private Formula variable(String nombre) {
        return v -> {
            BigDecimal valor = v.get(nombre);
            if (valor == null) throw new ErrorFormula("No hay valor para «" + nombre + "»");
            return valor;
        };
    }

    private Formula funcion(String nombre) {
        if (nombre.equals("no_calculable")) {
            String motivo = leerTexto();
            exigir(")");
            return _ -> {
                throw new ErrorFormula(motivo);
            };
        }
        List<Formula> args = new ArrayList<>();
        do {
            args.add(anidar(this::disyuncion));
        } while (simbolo(","));
        exigir(")");
        Formula a = args.getFirst();
        return switch (nombre) {
            case "si", "if" -> {
                contar(nombre, args, 3, 3);
                yield v -> args.get(cierto(a.evaluar(v)) ? 1 : 2).evaluar(v);
            }
            case "abs" -> {
                contar(nombre, args, 1, 1);
                yield v -> a.evaluar(v).abs();
            }
            case "raiz", "sqrt" -> {
                contar(nombre, args, 1, 1);
                yield v -> raizCuadrada(a.evaluar(v));
            }
            case "redondear", "round" -> {
                contar(nombre, args, 2, 2);
                yield v -> a.evaluar(v).setScale(decimales(args.get(1).evaluar(v)), RoundingMode.HALF_UP);
            }
            case "max" -> v -> args.stream().map(f -> f.evaluar(v)).reduce(BigDecimal::max).orElseThrow();
            case "min" -> v -> args.stream().map(f -> f.evaluar(v)).reduce(BigDecimal::min).orElseThrow();
            default -> throw error("No existe la función «" + nombre + "»");
        };
    }

    private Formula anidar(java.util.function.Supplier<Formula> parte) {
        if (++profundidad > PROFUNDIDAD_MAXIMA) throw error("Demasiados niveles");
        try {
            return parte.get();
        } finally {
            profundidad--;
        }
    }

    private static BigDecimal dividir(BigDecimal a, BigDecimal b) {
        if (b.signum() == 0) throw new ErrorFormula("División entre cero");
        return a.divide(b, PRECISION);
    }

    private static BigDecimal raizCuadrada(BigDecimal a) {
        if (a.signum() < 0) throw new ErrorFormula("Raíz de un número negativo");
        return a.sqrt(PRECISION);
    }

    private static int decimales(BigDecimal valor) {
        int n = valor.intValue();
        if (n < 0 || n > 15) throw new ErrorFormula("Solo se puede redondear entre 0 y 15 decimales");
        return n;
    }

    private static boolean cierto(BigDecimal valor) {
        return valor.signum() != 0;
    }

    private static BigDecimal logico(boolean valor) {
        return valor ? BigDecimal.ONE : BigDecimal.ZERO;
    }

    private void contar(String nombre, List<Formula> args, int minimo, int maximo) {
        if (args.size() < minimo || args.size() > maximo)
            throw error("La función «" + nombre + "» necesita " + minimo + " valores");
    }

    private String leerNombre() {
        int inicio = posicion;
        while (posicion < texto.length()
                && (Character.isLetterOrDigit(texto.charAt(posicion)) || texto.charAt(posicion) == '_')) posicion++;
        return texto.substring(inicio, posicion);
    }

    private String leerTexto() {
        exigir("\"");
        int fin = texto.indexOf('"', posicion);
        if (fin < 0) throw error("Falta cerrar las comillas");
        String contenido = texto.substring(posicion, fin);
        posicion = fin + 1;
        return contenido;
    }

    private boolean palabra(String... opciones) {
        saltarEspacios();
        int inicio = posicion;
        String leida = leerNombre();
        for (String opcion : opciones) if (opcion.equalsIgnoreCase(leida)) return true;
        posicion = inicio;
        return false;
    }

    private String primerSimbolo(String... opciones) {
        for (String opcion : opciones) if (simbolo(opcion)) return opcion;
        return null;
    }

    private boolean simbolo(String simbolo) {
        saltarEspacios();
        if (!texto.startsWith(simbolo, posicion)) return false;
        posicion += simbolo.length();
        return true;
    }

    private void exigir(String simbolo) {
        if (!simbolo(simbolo)) throw error("Falta «" + simbolo + "»");
    }

    private void saltarEspacios() {
        while (posicion < texto.length() && Character.isWhitespace(texto.charAt(posicion))) posicion++;
    }

    private ErrorFormula error(String mensaje) {
        return new ErrorFormula(mensaje + " en la posición " + (posicion + 1));
    }
}
