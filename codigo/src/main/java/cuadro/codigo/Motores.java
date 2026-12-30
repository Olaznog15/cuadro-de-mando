package cuadro.codigo;

import bsh.Interpreter;
import bsh.TargetError;
import cuadro.programas.Lenguaje;
import groovy.lang.Binding;
import groovy.lang.GroovyShell;
import groovy.lang.Script;
import java.sql.Connection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;
import javax.sql.DataSource;
import org.codehaus.groovy.runtime.InvokerHelper;
import org.python.core.CodeFlag;
import org.python.core.CompileMode;
import org.python.core.CompilerFlags;
import org.python.core.Py;
import org.python.core.PyCode;
import org.python.core.PyException;
import org.python.core.PyNone;
import org.python.core.PyObject;
import org.python.core.PyStringMap;
import org.python.core.PySystemState;
import org.python.util.PythonInterpreter;

/** Cada lenguaje, con las mismas reglas para todos. */
final class Motores {
    private static final String[] RESULTADO = {"resultado", "ans", "score"};
    private static final int MEMORIA = 200;

    /** Los textos ya preparados, porque una fórmula se repite con cada medición. */
    private static final Map<String, Object> PREPARADOS = new LinkedHashMap<>(16, .75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Object> e) {
            return size() > MEMORIA;
        }
    };
    private static ScriptEngine r;

    private Motores() {}

    static void comprobar(Lenguaje lenguaje, String texto) throws Exception {
        switch (lenguaje) {
            case GROOVY -> groovy(texto);
            case BEANSHELL -> new Interpreter().eval("if (false) {\n" + arreglar(texto) + "\n;}");
            case PYTHON -> python(texto);
            case R -> r().eval("parse(text = \"" + signos(texto).replace("\\", "\\\\").replace("\"", "\\\"") + "\")");
            case JASPER -> Informes.preparar(texto);
            case FREEMARKER -> Paginas.preparar(texto);
            case MDX -> Cubos.comprobar(texto);
            case SIMPLE -> throw new IllegalArgumentException();
        }
    }

    /** @param variables al terminar contiene los cambios que haya hecho el código */
    static Object ejecutar(Lenguaje lenguaje, String texto, Map<String, Object> variables) throws Exception {
        return switch (lenguaje) {
            case GROOVY -> {
                Binding b = new Binding(variables);
                Script s = InvokerHelper.createScript(groovy(texto), b);
                Object ultimo = s.run();
                yield elegir(ultimo, n -> b.hasVariable(n) ? b.getVariable(n) : null);
            }
            case BEANSHELL -> {
                Interpreter i = new Interpreter();
                for (String n : RESULTADO) i.set(n, null); // si no, lo que se pone dentro de un «if» no sale de él
                for (var v : variables.entrySet()) i.set(v.getKey(), v.getValue());
                Object ultimo = i.eval(arreglar(texto));
                yield elegir(ultimo, i::get);
            }
            case PYTHON -> {
                PyStringMap espacio = new PyStringMap();
                variables.forEach((n, v) -> espacio.__setitem__(n, Py.java2py(v)));
                PySystemState sistema = Py.getSystemState();
                sistema.stdout = Py.java2py(System.out);
                PyObject ultimo = Py.runCode(python(texto), espacio, espacio);
                yield elegir(ultimo, espacio::__finditem__);
            }
            case R -> {
                ScriptEngine motor = r();
                motor.getBindings(javax.script.ScriptContext.ENGINE_SCOPE).clear();
                for (var v : variables.entrySet()) motor.put(v.getKey(), v.getValue());
                motor.getContext().setWriter(new java.io.PrintWriter(System.out, true));
                Object ultimo = motor.eval(signos(texto));
                yield elegir(ultimo, motor::get);
            }
            case JASPER -> variables.containsKey("valores") ? Informes.pdf(texto, textos(variables.get("valores")), textos(variables.get("archivos")), (Connection) variables.get("conexion"))
                    : Informes.parametros(texto);
            case FREEMARKER -> Paginas.hacer(texto, variables);
            case MDX -> Cubos.hacer(texto, (String) variables.get("consulta"), (String) variables.getOrDefault("idioma", "es"),
                    (DataSource) variables.get("origen"));
            case SIMPLE -> throw new IllegalArgumentException();
        };
    }

    private static Map<String, String> textos(Object mapa) {
        Map<String, String> m = new LinkedHashMap<>();
        ((Map<?, ?>) mapa).forEach((k, v) -> m.put(k.toString(), v == null ? "" : v.toString()));
        return m;
    }

    /** Convierte los valores propios de cada lenguaje. */
    static Object deJava(Object valor) {
        if (valor instanceof PyObject p) return p instanceof PyNone ? null : p.__tojava__(Object.class);
        if (valor instanceof bsh.Primitive p) return p.getValue();
        if (valor == null || !valor.getClass().getName().startsWith("org.renjin")) return valor;
        try { // Renjin no viene con la aplicación
            Class<?> vector = Class.forName("org.renjin.sexp.Vector");
            if (!vector.isInstance(valor) || (int) vector.getMethod("length").invoke(valor) == 0) return null;
            return vector.getMethod("getElementAsObject", int.class).invoke(valor, 0);
        } catch (ReflectiveOperationException e) {
            return valor.toString();
        }
    }

    /** La causa más concreta, que es la que ayuda a corregir el código. */
    static String mensaje(Throwable e) {
        Throwable causa = e;
        while (true) {
            Throwable siguiente = causa instanceof TargetError t ? t.getTarget() : causa.getCause();
            if (siguiente == null || siguiente == causa) break;
            causa = siguiente;
        }
        if (causa instanceof PyException p) return p.toString().strip();
        return causa.getMessage() == null ? causa.toString() : causa.getMessage().strip();
    }

    @FunctionalInterface
    private interface Lector {
        Object leer(String nombre) throws Exception;
    }

    private static Object elegir(Object ultimo, Lector lector) throws Exception {
        for (String nombre : RESULTADO) {
            Object valor = deJava(lector.leer(nombre));
            if (valor != null) return valor;
        }
        return ultimo;
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends Script> groovy(String texto) {
        return (Class<? extends Script>) PREPARADOS.computeIfAbsent(Lenguaje.GROOVY + texto, _ -> new GroovyShell().parse(arreglar(texto)).getClass());
    }

    /** Si el texto es una sola expresión, su valor es el resultado. Con división exacta: 1 / 2 es 0,5. */
    private static PyCode python(String texto) {
        if (!PREPARADOS.containsKey(Lenguaje.PYTHON.name())) {
            Properties opciones = new Properties();
            opciones.setProperty("python.cachedir.skip", "true");
            opciones.setProperty("python.import.site", "false");
            PythonInterpreter.initialize(System.getProperties(), opciones, new String[0]);
        }
        PREPARADOS.put(Lenguaje.PYTHON.name(), true);
        return (PyCode) PREPARADOS.computeIfAbsent(Lenguaje.PYTHON + texto, _ -> {
            CompilerFlags opciones = new CompilerFlags(CompilerFlags.getCompilerFlags().toBits() | CodeFlag.CO_FUTURE_DIVISION.flag);
            String limpio = signos(texto).strip().replace("\r\n", "\n") + "\n";
            try {
                return Py.compile_flags(limpio, "codigo", CompileMode.eval, opciones);
            } catch (PyException _) {
                return Py.compile_flags(limpio, "codigo", CompileMode.exec, opciones);
            }
        });
    }

    private static ScriptEngine r() {
        if (r == null) r = new ScriptEngineManager().getEngineByName("Renjin");
        if (r == null) throw new IllegalStateException("Para usar R, copia el archivo de Renjin en la carpeta «lenguajes»");
        return r;
    }

    private static String signos(String texto) {
        return texto.replace('÷', '/').replace('×', '*').replace('−', '-');
    }

    /** Como en bamboobsc, abs y sqrt funcionan en Groovy y BeanShell sin escribir «Math.». */
    private static String arreglar(String texto) {
        return signos(texto).replaceAll("(?<![\\w.])(abs|sqrt)\\(", "Math.$1(");
    }
}
