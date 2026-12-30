package cuadro.codigo;

import cuadro.consultas.Controladores;
import cuadro.programas.Interprete.Acceso;
import cuadro.programas.Lenguaje;
import cuadro.util.Json;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.sqlite.SQLiteConfig;

/** El otro proceso de {@link ProcesoAparte}. Termina cuando se cierra su entrada, así que nunca se queda solo. */
final class Hijo {
    private static final int SALIDA_MAXIMA = 100_000;
    private static final int PROFUNDIDAD_MAXIMA = 20;
    /** Quita restos como 0,30000000000000004. */
    private static final MathContext CIFRAS = new MathContext(15);

    private Hijo() {}

    public static void main(String[] args) throws IOException {
        PrintStream respuestas = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        BufferedReader peticiones = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        String linea;
        while ((linea = peticiones.readLine()) != null) respuestas.println(Json.escribir(atender(args[0], Json.leerObjeto(linea))));
    }

    private static Map<String, Object> atender(String datos, Map<String, Object> peticion) {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        System.setOut(new PrintStream(salida, true, StandardCharsets.UTF_8));
        Map<String, Object> respuesta = new LinkedHashMap<>();
        try {
            Lenguaje lenguaje = Lenguaje.valueOf((String) peticion.get("lenguaje"));
            String texto = (String) peticion.get("texto");
            if (texto == null) { // solo se pide que cargue el lenguaje
                if (lenguaje.calcula()) Motores.ejecutar(lenguaje, "1", new LinkedHashMap<>());
                return respuesta;
            }
            if (!(peticion.get("variables") instanceof Map<?, ?> recibidas)) {
                Motores.comprobar(lenguaje, texto);
                return respuesta;
            }
            Map<String, Object> variables = new LinkedHashMap<>();
            recibidas.forEach((nombre, valor) -> variables.put(nombre.toString(), entrante(valor)));
            Acceso acceso = Acceso.valueOf((String) peticion.get("acceso"));
            Object valor;
            Origen origen = !lenguaje.calcula() && variables.remove("fuente") instanceof Map<?, ?> f ? () -> abrir(f) : () -> abrir(datos, acceso);
            try (Connection conexion = acceso == Acceso.NINGUNO ? null : origen.abrir()) {
                Map<String, Object> todas = new LinkedHashMap<>(variables);
                if (conexion != null) todas.put("conexion", conexion);
                if (lenguaje == Lenguaje.MDX) todas.put("origen", origen.comoFuente());
                valor = Motores.ejecutar(lenguaje, texto, todas);
            }
            System.out.flush();
            String escrito = salida.toString(StandardCharsets.UTF_8);
            respuesta.put("valor", lenguaje.calcula() ? saliente(valor, 0) : valor);
            if (lenguaje.calcula()) respuesta.put("variables", saliente(variables, 0));
            respuesta.put("salida", escrito.substring(0, Math.min(SALIDA_MAXIMA, escrito.length())));
        } catch (Throwable e) { // también StackOverflowError y OutOfMemoryError del código ajeno
            respuesta.put("error", Motores.mensaje(e));
        }
        return respuesta;
    }

    private static Connection abrir(Map<?, ?> fuente) throws SQLException {
        return new Controladores(Path.of(fuente.get("controladores").toString()))
                .abrir(fuente.get("url").toString(), fuente.get("usuario").toString(), fuente.get("clave").toString());
    }

    private static Connection abrir(String datos, Acceso acceso) throws SQLException {
        SQLiteConfig opciones = new SQLiteConfig();
        opciones.setReadOnly(acceso == Acceso.LECTURA);
        opciones.setBusyTimeout(5000);
        opciones.enforceForeignKeys(true);
        opciones.setDateStringFormat("yyyy-MM-dd");
        return opciones.createConnection("jdbc:sqlite:" + datos);
    }

    /** Los números llegan como double porque es lo que entienden todos los lenguajes, y las listas y mapas se pueden cambiar. */
    private static Object entrante(Object valor) {
        return switch (valor) {
            case BigDecimal n -> n.doubleValue();
            case List<?> lista -> {
                List<Object> copia = new ArrayList<>();
                lista.forEach(v -> copia.add(entrante(v)));
                yield copia;
            }
            case Map<?, ?> mapa -> {
                Map<String, Object> copia = new LinkedHashMap<>();
                mapa.forEach((k, v) -> copia.put(k.toString(), entrante(v)));
                yield copia;
            }
            case null, default -> valor;
        };
    }

    static Object saliente(Object valor, int profundidad) {
        if (profundidad > PROFUNDIDAD_MAXIMA) return null;
        return switch (Motores.deJava(valor)) {
            case null -> null;
            case BigDecimal n -> n;
            case Number n -> Double.isFinite(n.doubleValue()) ? new BigDecimal(n.toString()).round(CIFRAS) : n.toString();
            case Boolean b -> b;
            case Map<?, ?> mapa -> {
                Map<String, Object> copia = new LinkedHashMap<>();
                mapa.forEach((k, v) -> copia.put(String.valueOf(k), saliente(v, profundidad + 1)));
                yield copia;
            }
            case Iterable<?> lista -> {
                List<Object> copia = new ArrayList<>();
                lista.forEach(v -> copia.add(saliente(v, profundidad + 1)));
                yield copia;
            }
            case Object otro -> otro.toString();
        };
    }
}
