package cuadro.cuadromando;

import cuadro.calculo.Frecuencia;
import cuadro.cuadromando.Campo.Clase;
import cuadro.datos.Base;
import cuadro.util.ErrorUso;
import cuadro.util.TextoCsv;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Lleva fichas y mediciones a CSV y las trae de vuelta. La primera fila tiene los nombres de los campos y los enlaces van
 * por código. Al importar, una ficha con un código que ya existe se cambia; las demás se crean.
 */
public final class Csv {
    /** @param fila la primera es la 1, sin contar los títulos */
    public record Fallo(int fila, String motivo) {}

    /** @param guardadas 0 si hay algún fallo, porque entonces no se guarda nada */
    public record Resultado(int guardadas, List<Fallo> fallos) {}

    private static final class Deshacer extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    private static final String CODIGO = "codigo";
    private static final String PESO = "peso";
    private static final int FALLOS_MAXIMOS = 50;
    private static final List<String> MEDICION = List.of("kpi", "frecuencia", "fecha", "departamento", "empleado", "objetivo", "real");
    /** Lo que vale una ficha nueva cuando el archivo no lo dice. */
    private static final Map<String, Object> INICIALES = Map.of("margen", BigDecimal.ZERO, "activo", true, "por_departamento", true, "por_empleado", true);

    private final Base base;
    private final Fichas fichas;
    private final CuadroMando cuadro;

    public Csv(Base base, Fichas fichas, CuadroMando cuadro) {
        this.base = base;
        this.fichas = fichas;
        this.cuadro = cuadro;
    }

    public String exportar(Ficha ficha) {
        return base.transaccion(() -> {
            Map<Ficha, Map<Long, String>> codigos = new HashMap<>();
            List<List<String>> filas = new ArrayList<>(List.of(columnas(ficha)));
            for (var f : fichas.listar(ficha)) {
                List<String> fila = new ArrayList<>(List.of((String) f.get(CODIGO)));
                for (Campo c : ficha.campos()) fila.add(texto(c, f.get(c.nombre()), codigos));
                if (ficha.padre() != null) fila.add(((BigDecimal) f.get(PESO)).toPlainString());
                filas.add(fila);
            }
            return TextoCsv.escribir(filas);
        });
    }

    /** @param permite si la cuenta puede consultar las mediciones de ese departamento o empleado; las demás no salen */
    public String exportarMediciones(BiPredicate<Long, Long> permite) {
        List<List<String>> filas = new ArrayList<>(List.of(MEDICION));
        base.consultar("""
                SELECT k.codigo, m.frecuencia, m.fecha, ifnull(d.codigo, ''), ifnull(e.codigo, ''), m.objetivo, m.real, d.id, e.id FROM medicion m
                JOIN kpi k ON k.id = m.kpi LEFT JOIN departamento d ON d.id = m.departamento LEFT JOIN empleado e ON e.id = m.empleado
                ORDER BY k.id, m.frecuencia, m.fecha, d.id, e.id""", r -> {
            return permite.test(id(r.getString(8)), id(r.getString(9))) && filas.add(List.of(r.getString(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6), r.getString(7)));
        });
        return TextoCsv.escribir(filas);
    }

    public Resultado importar(Ficha ficha, String csv) {
        return porFilas(csv, columnas(ficha), (fila, titulos) -> {
            String codigo = fila.getOrDefault(CODIGO, "");
            Long id = codigo.isEmpty() ? null : buscar(ficha, codigo);
            Map<String, Object> valores = new LinkedHashMap<>(id == null ? INICIALES : fichas.leer(ficha, id));
            for (Campo c : ficha.campos()) if (titulos.contains(c.nombre())) valores.put(c.nombre(), valor(c, fila.get(c.nombre())));
            long guardada = fichas.guardar(ficha, id, codigo, valores);
            if (!fila.getOrDefault(PESO, "").isEmpty()) fichas.ponerPeso(ficha, guardada, decimal(PESO, fila.get(PESO)));
        });
    }

    /** @param comprobar falla si la cuenta no puede usar las mediciones de ese departamento o empleado */
    public Resultado importarMediciones(String csv, BiConsumer<Long, Long> comprobar) {
        return porFilas(csv, MEDICION, (fila, _) -> {
            Long departamento = enlaceOpcional(Ficha.DEPARTAMENTO, fila.getOrDefault("departamento", ""));
            Long empleado = enlaceOpcional(Ficha.EMPLEADO, fila.getOrDefault("empleado", ""));
            comprobar.accept(departamento, empleado);
            Frecuencia frecuencia = Stream.of(Frecuencia.values()).filter(f -> f.name().equals(obligatorio(fila, "frecuencia"))).findFirst()
                    .orElseThrow(() -> noValida("frecuencia"));
            cuadro.medir(enlace(Ficha.KPI, obligatorio(fila, "kpi")), frecuencia, fecha("fecha", obligatorio(fila, "fecha")), departamento, empleado,
                    decimal("objetivo", obligatorio(fila, "objetivo")), decimal("real", obligatorio(fila, "real")));
        });
    }

    /** Guarda todas las filas o ninguna, y reúne los fallos para corregirlos de una vez. */
    private Resultado porFilas(String csv, List<String> admitidos, BiConsumer<Map<String, String>, List<String>> guardar) {
        List<List<String>> filas = TextoCsv.leer(csv);
        if (filas.size() < 2) throw new ErrorUso("El archivo no tiene filas");
        List<String> titulos = filas.getFirst().stream().map(t -> t.strip().toLowerCase(Locale.ROOT)).toList();
        for (String t : titulos) if (!admitidos.contains(t)) throw new ErrorUso("Columna desconocida: " + t);
        List<Fallo> fallos = new ArrayList<>();
        try {
            return base.transaccion(() -> {
                for (int i = 1; i < filas.size() && fallos.size() < FALLOS_MAXIMOS; i++) {
                    try {
                        guardar.accept(porTitulo(titulos, filas.get(i)), titulos);
                    } catch (ErrorUso e) {
                        fallos.add(new Fallo(i, e.getMessage()));
                    }
                }
                if (!fallos.isEmpty()) throw new Deshacer();
                return new Resultado(filas.size() - 1, fallos);
            });
        } catch (Deshacer e) {
            return new Resultado(0, fallos);
        }
    }

    private static Map<String, String> porTitulo(List<String> titulos, List<String> celdas) {
        if (celdas.size() != titulos.size()) throw new ErrorUso("Tiene " + celdas.size() + " columnas y los títulos son " + titulos.size());
        Map<String, String> fila = new HashMap<>();
        for (int i = 0; i < titulos.size(); i++) fila.put(titulos.get(i), celdas.get(i).strip());
        return fila;
    }

    private static List<String> columnas(Ficha ficha) {
        return Stream.of(Stream.of(CODIGO), ficha.campos().stream().map(Campo::nombre), ficha.padre() == null ? Stream.<String>empty() : Stream.of(PESO))
                .flatMap(s -> s).toList();
    }

    private String texto(Campo c, Object valor, Map<Ficha, Map<Long, String>> codigos) {
        if (valor == null) return "";
        return switch (c.clase()) {
            case DECIMAL -> ((BigDecimal) valor).toPlainString();
            case CASILLA -> Boolean.TRUE.equals(valor) ? "1" : "0";
            case ENLACE -> codigos(c.destino(), codigos).get((Long) valor);
            case ENLACES -> ((List<?>) valor).stream().map(id -> codigos(c.destino(), codigos).get((Long) id)).collect(Collectors.joining(", "));
            default -> valor.toString();
        };
    }

    private Map<Long, String> codigos(Ficha ficha, Map<Ficha, Map<Long, String>> leidos) {
        return leidos.computeIfAbsent(ficha, f -> {
            Map<Long, String> codigos = new HashMap<>();
            base.consultar("SELECT id, codigo FROM " + f.tabla(), r -> codigos.put(r.getLong(1), r.getString(2)));
            return codigos;
        });
    }

    private Object valor(Campo c, String texto) {
        if (texto.isEmpty() && c.clase() != Clase.ENLACES) return null;
        return switch (c.clase()) {
            case DECIMAL -> decimal(c.nombre(), texto);
            case FECHA -> fecha(c.nombre(), texto);
            case CASILLA -> switch (texto) {
                case "1" -> true;
                case "0" -> false;
                default -> throw new ErrorUso("«" + c.nombre() + "» tiene que ser 1 o 0");
            };
            case ENLACE -> enlace(c.destino(), texto);
            case ENLACES -> Stream.of(texto.split(",")).map(String::strip).filter(x -> !x.isEmpty()).map(x -> enlace(c.destino(), x)).toList();
            default -> texto;
        };
    }

    private Long enlaceOpcional(Ficha destino, String codigo) {
        return codigo.isEmpty() ? null : enlace(destino, codigo);
    }

    private Long enlace(Ficha destino, String codigo) {
        Long id = buscar(destino, codigo);
        if (id == null) throw new ErrorUso("No existe el código " + codigo);
        return id;
    }

    private Long buscar(Ficha ficha, String codigo) {
        return base.consultar("SELECT id FROM " + ficha.tabla() + " WHERE codigo = ?", r -> r.getLong(1), codigo).stream().findFirst().orElse(null);
    }

    private static String obligatorio(Map<String, String> fila, String nombre) {
        String valor = fila.getOrDefault(nombre, "");
        if (valor.isEmpty()) throw new ErrorUso("Falta «" + nombre + "»");
        return valor;
    }

    private static ErrorUso noValida(String nombre) {
        return new ErrorUso("Opción no válida en «" + nombre + "»");
    }

    private static BigDecimal decimal(String nombre, String texto) {
        String normal = texto.replace(',', '.');
        if (!normal.matches("-?\\d{1,20}(\\.\\d{1,10})?")) throw new ErrorUso("Número no válido en «" + nombre + "»");
        return new BigDecimal(normal);
    }

    private static LocalDate fecha(String nombre, String texto) {
        try {
            LocalDate f = LocalDate.parse(texto);
            if (f.getYear() >= 1900 && f.getYear() <= 2200) return f;
        } catch (DateTimeException e) {
            // se avisa abajo
        }
        throw new ErrorUso("Fecha no válida en «" + nombre + "»");
    }

    private static Long id(String valor) {
        return valor == null ? null : Long.valueOf(valor);
    }
}
