package cuadro.cuadromando;

import cuadro.archivos.Transferencias;
import cuadro.calculo.ErrorFormula;
import cuadro.calculo.Frecuencia;
import cuadro.cuadromando.Campo.Clase;
import cuadro.datos.Base;
import cuadro.programas.Lenguaje;
import cuadro.programas.Programas;
import cuadro.util.ErrorUso;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Crea, edita y borra las fichas. Los nombres de tablas y columnas salen siempre de {@link Ficha}, nunca de lo que
 * escribe la persona.
 */
public final class Fichas {
    private static final BigDecimal CIEN = BigDecimal.valueOf(100);

    private final Base base;
    private final Programas programas;
    private final boolean conCodigo;

    public Fichas(Base base, Programas programas) {
        this(base, programas, true);
    }

    private Fichas(Base base, Programas programas, boolean conCodigo) {
        this.base = base;
        this.programas = programas;
        this.conCodigo = conCodigo;
    }

    /** Las mismas, para quien no puede escribir código porque se ejecuta con los permisos de este equipo. */
    public Fichas sinCodigo() {
        return new Fichas(base, programas, false);
    }

    /** Cada fila lleva id, código, los campos de la ficha y, si lo tiene, el peso. */
    public List<Map<String, Object>> listar(Ficha ficha) {
        comprobarPermiso(ficha);
        return base.transaccion(() -> {
            List<Map<String, Object>> filas = base.consultar("SELECT * FROM " + ficha.tabla() + " ORDER BY id", r -> leer(ficha, r));
            for (Campo c : ficha.campos()) {
                if (c.clase() != Clase.ENLACES) continue;
                Map<Long, List<Long>> enlaces = new LinkedHashMap<>();
                base.consultar("SELECT %1$s, %2$s FROM %1$s_%2$s ORDER BY %2$s".formatted(ficha.tabla(), c.nombre()),
                        r -> enlaces.computeIfAbsent(r.getLong(1), _ -> new ArrayList<>()).add(r.getLong(2)));
                for (var fila : filas) fila.put(c.nombre(), enlaces.getOrDefault((Long) fila.get("id"), List.of()));
            }
            return filas;
        });
    }

    Map<String, Object> leer(Ficha ficha, long id) {
        return listar(ficha).stream().filter(f -> f.get("id").equals(id)).findFirst().orElseThrow(Fichas::noExiste);
    }

    /** Sin comprobar que el grupo sume 100, porque al importar se ponen uno a uno. */
    void ponerPeso(Ficha ficha, long id, BigDecimal peso) {
        if (peso.signum() < 0) throw new ErrorUso("Un peso no puede ser negativo");
        base.ejecutar("UPDATE " + ficha.tabla() + " SET peso = ? WHERE id = ?", peso, id);
    }

    /**
     * @param id null para crear una ficha nueva
     * @param codigo vacío para que se cree solo, o para no cambiarlo
     * @param recibidos un valor del tipo que corresponda por cada campo: String, BigDecimal, LocalDate, Boolean, Long o List de Long
     */
    public long guardar(Ficha ficha, Long id, String codigo, Map<String, Object> recibidos) {
        comprobarPermiso(ficha);
        return base.transaccion(() -> {
            Map<String, Object> valores = cambiados(ficha, recibidos, programas.alGuardar("ANTES", ficha.name(), conId(id, recibidos)));
            Map<String, Object> columnas = new LinkedHashMap<>();
            for (Campo c : ficha.campos()) if (c.clase() != Clase.ENLACES) columnas.put(c.nombre(), columna(c, valores));
            comprobar(ficha, valores);
            if (id != null) ficha.campos().stream().filter(c -> c.clase() == Clase.CLAVE).map(Campo::nombre).forEach(n -> columnas.remove(n, ""));
            if (!codigo.isBlank()) columnas.put("codigo", codigoLibre(ficha, id, codigo.strip()));
            Object padreAnterior = id == null ? null : padre(ficha, id);
            boolean nuevaEnElGrupo = ficha.padre() != null && !columnas.get(ficha.padre()).equals(padreAnterior);
            // La primera de un grupo pesa 100. Las siguientes empiezan en 0, hasta que se reparta el peso.
            if (nuevaEnElGrupo) columnas.put("peso", hermanas(ficha, columnas.get(ficha.padre())).isEmpty() ? CIEN : BigDecimal.ZERO);
            long guardada = id == null ? insertar(ficha, columnas) : actualizar(ficha, id, columnas);
            for (Campo c : ficha.campos()) if (c.clase() == Clase.ENLACES) enlazar(ficha, c, guardada, valores);
            programas.alGuardar("DESPUES", ficha.name(), conId(guardada, valores));
            return guardada;
        });
    }

    public void borrar(Ficha ficha, long id) {
        comprobarPermiso(ficha);
        try {
            if (base.ejecutar("DELETE FROM " + ficha.tabla() + " WHERE id = ?", id) == 0) throw noExiste();
        } catch (Base.ErrorDatos e) {
            if (e.enUso()) throw new ErrorUso("No se puede eliminar porque otros datos dependen de esta ficha");
            throw e;
        }
    }

    /** Reparte el peso entre todos los elementos activos del mismo grupo. Tiene que sumar 100. */
    public void repartirPesos(Ficha ficha, long padre, Map<Long, BigDecimal> pesos) {
        if (ficha.padre() == null) throw new ErrorUso("Esa ficha no tiene peso");
        base.transaccion(() -> {
            if (!pesos.keySet().equals(new java.util.HashSet<>(hermanas(ficha, padre))))
                throw new ErrorUso("La lista ha cambiado mientras la editabas. Vuelve a abrirla");
            if (pesos.values().stream().anyMatch(p -> p.signum() < 0)) throw new ErrorUso("Un peso no puede ser negativo");
            BigDecimal suma = pesos.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            if (suma.compareTo(CIEN) != 0)
                throw new ErrorUso("Los pesos tienen que sumar 100 y ahora suman " + suma.stripTrailingZeros().toPlainString());
            pesos.forEach((id, peso) -> base.ejecutar("UPDATE " + ficha.tabla() + " SET peso = ? WHERE id = ?", peso, id));
            return null;
        });
    }

    private static Map<String, Object> leer(Ficha ficha, ResultSet r) throws SQLException {
        Map<String, Object> fila = new LinkedHashMap<>();
        fila.put("id", r.getLong("id"));
        fila.put("codigo", r.getString("codigo"));
        for (Campo c : ficha.campos()) {
            String valor = c.clase() == Clase.ENLACES ? null : r.getString(c.nombre());
            fila.put(c.nombre(), valor == null ? null : switch (c.clase()) {
                case DECIMAL -> new BigDecimal(valor);
                case CASILLA -> valor.equals("1");
                case ENLACE, FUENTE -> Long.valueOf(valor);
                case FECHA -> LocalDate.parse(valor);
                case CLAVE -> "";
                default -> valor;
            });
        }
        if (ficha.padre() != null) fila.put("peso", new BigDecimal(r.getString("peso")));
        return fila;
    }

    private static Object columna(Campo c, Map<String, Object> valores) {
        Object valor = valores.get(c.nombre());
        if ((valor == null || valor.equals("")) && c.obligatorio()) throw new ErrorUso("Falta «" + c.nombre() + "»");
        return switch (c.clase()) {
            case CASILLA -> Boolean.TRUE.equals(valor) ? 1 : 0;
            case TEXTO, PARRAFO, CODIGO, CLAVE -> valor == null ? "" : valor;
            case OPCION -> {
                Object elegida = valor == null ? "" : valor;
                if (!c.opciones().contains(elegida)) throw new ErrorUso("Opción no válida en «" + c.nombre() + "»");
                yield elegida;
            }
            default -> valor;
        };
    }

    private long insertar(Ficha ficha, Map<String, Object> columnas) {
        columnas.computeIfAbsent("codigo", _ -> codigoNuevo(ficha));
        ejecutar("INSERT INTO %s (%s) VALUES (%s)".formatted(ficha.tabla(), String.join(", ", columnas.keySet()),
                String.join(", ", columnas.keySet().stream().map(_ -> "?").toList())), columnas.values());
        return base.consultar("SELECT last_insert_rowid()", r -> r.getLong(1)).getFirst();
    }

    private long actualizar(Ficha ficha, long id, Map<String, Object> columnas) {
        List<Object> valores = new ArrayList<>(columnas.values());
        valores.add(id);
        if (ejecutar("UPDATE %s SET %s = ? WHERE id = ?".formatted(ficha.tabla(), String.join(" = ?, ", columnas.keySet())), valores) == 0)
            throw noExiste();
        return id;
    }

    private int ejecutar(String sql, Collection<Object> valores) {
        try {
            return base.ejecutar(sql, valores.toArray());
        } catch (Base.ErrorDatos e) {
            if (e.enUso()) throw new ErrorUso("Uno de los elementos elegidos ya no existe");
            throw e;
        }
    }

    private void enlazar(Ficha ficha, Campo c, long id, Map<String, Object> valores) {
        String tabla = ficha.tabla() + "_" + c.nombre();
        base.ejecutar("DELETE FROM %s WHERE %s = ?".formatted(tabla, ficha.tabla()), id);
        if (!(valores.get(c.nombre()) instanceof List<?> elegidos)) return;
        for (Object otro : new java.util.LinkedHashSet<>(elegidos))
            ejecutar("INSERT INTO %s (%s, %s) VALUES (?, ?)".formatted(tabla, ficha.tabla(), c.nombre()), List.of(id, otro));
        if (c.destino() == ficha) comprobarSinCiclos(ficha, tabla, id);
    }

    private void comprobarSinCiclos(Ficha ficha, String tabla, long id) {
        boolean ciclo = !base.consultar("""
                WITH RECURSIVE arriba (id) AS (
                  SELECT superior FROM %1$s WHERE %2$s = ?
                  UNION SELECT s.superior FROM %1$s s JOIN arriba a ON s.%2$s = a.id)
                SELECT 1 FROM arriba WHERE id = ?""".formatted(tabla, ficha.tabla()), _ -> true, id, id).isEmpty();
        if (ciclo) throw new ErrorUso("No puede depender de sí mismo, ni directamente ni a través de otros");
    }

    private Long padre(Ficha ficha, long id) {
        if (ficha.padre() == null) return null;
        return base.consultar("SELECT %s FROM %s WHERE id = ?".formatted(ficha.padre(), ficha.tabla()), r -> r.getLong(1), id)
                .stream().findFirst().orElseThrow(Fichas::noExiste);
    }

    private List<Long> hermanas(Ficha ficha, Object padre) {
        String activas = ficha == Ficha.KPI ? " AND activo = 1" : "";
        return base.consultar("SELECT id FROM %s WHERE %s = ?%s".formatted(ficha.tabla(), ficha.padre(), activas), r -> r.getLong(1), padre);
    }

    private String codigoNuevo(Ficha ficha) {
        long numero = base.consultar("SELECT ifnull(max(id), 0) FROM " + ficha.tabla(), r -> r.getLong(1)).getFirst();
        String codigo;
        do codigo = ficha.prefijo + "-" + ++numero; while (codigoOcupado(ficha, null, codigo));
        return codigo;
    }

    private String codigoLibre(Ficha ficha, Long id, String codigo) {
        if (codigoOcupado(ficha, id, codigo)) throw new ErrorUso("Ya existe el código " + codigo);
        return codigo;
    }

    private boolean codigoOcupado(Ficha ficha, Long id, String codigo) {
        return !base.consultar("SELECT 1 FROM " + ficha.tabla() + " WHERE codigo = ? AND id IS NOT ?", _ -> true, codigo, id).isEmpty();
    }

    private void comprobarPermiso(Ficha ficha) {
        if (ficha.administrada() && !conCodigo) throw sinPermiso();
    }

    static ErrorUso valorNoValido(String nombre) {
        return new ErrorUso("Un programa ha puesto un valor no válido en «" + nombre + "»");
    }

    private static ErrorUso sinPermiso() {
        return new ErrorUso("Solo quien administra puede escribir código");
    }

    private static Map<String, Object> conId(Long id, Map<String, Object> valores) {
        Map<String, Object> todos = new LinkedHashMap<>(valores);
        todos.put("id", id);
        return todos;
    }

    /** Lo que ha cambiado un programa, con el tipo que corresponde a cada campo. */
    private static Map<String, Object> cambiados(Ficha ficha, Map<String, Object> antes, Map<String, Object> despues) {
        Map<String, Object> valores = new LinkedHashMap<>(antes);
        for (Campo c : ficha.campos()) {
            Object nuevo = despues.get(c.nombre());
            if (java.util.Objects.equals(nuevo, antes.get(c.nombre()))) continue;
            try {
                valores.put(c.nombre(), nuevo == null ? null : switch (c.clase()) {
                    case DECIMAL -> new BigDecimal(nuevo.toString());
                    case FECHA -> LocalDate.parse(nuevo.toString());
                    case CASILLA -> (Boolean) nuevo;
                    case ENLACE, FUENTE -> new BigDecimal(nuevo.toString()).longValueExact();
                    case ENLACES -> ((List<?>) nuevo).stream().map(n -> new BigDecimal(n.toString()).longValueExact()).toList();
                    default -> nuevo.toString();
                });
            } catch (RuntimeException e) {
                throw valorNoValido(c.nombre());
            }
        }
        return valores;
    }

    /** Reglas propias de cada ficha. */
    private void comprobar(Ficha ficha, Map<String, Object> v) {
        switch (ficha) {
            case KPI -> {
                ordenados(v, "objetivo", "maximo", "El valor máximo tiene que ser mayor que el objetivo");
                ordenados(v, "minimo", "objetivo", "El objetivo tiene que ser mayor que el valor mínimo");
                entre(v, "margen", 0, 100);
            }
            case PERSPECTIVA, OBJETIVO -> ordenados(v, "minimo", "objetivo", "El objetivo tiene que ser mayor que el valor mínimo");
            case DEPARTAMENTO -> {
                entre(v, "latitud", -90, 90);
                entre(v, "longitud", -180, 180);
                if ((v.get("latitud") == null) != (v.get("longitud") == null))
                    throw new ErrorUso("Escribe la latitud y la longitud, o ninguna de las dos");
            }
            case FORMULA, TENDENCIA, AGREGACION, PROGRAMA -> {
                Lenguaje lenguaje = Lenguaje.valueOf((String) v.get("lenguaje"));
                if (lenguaje != Lenguaje.SIMPLE && !conCodigo) throw sinPermiso();
                try {
                    programas.comprobar(lenguaje, (String) v.get("texto"));
                } catch (ErrorFormula e) {
                    throw new ErrorUso("Fórmula mal escrita. " + e.getMessage());
                }
                if ("".equals(v.getOrDefault("momento", "")) != "".equals(v.getOrDefault("sobre", "")))
                    throw new ErrorUso("Elige el momento y la clase de ficha, o ninguno de los dos");
            }
            case PLANTILLA -> comprobar(Lenguaje.JASPER, v, "texto");
            case FORMULARIO -> {
                comprobar(Lenguaje.FREEMARKER, v, "pagina");
                comprobar(Lenguaje.valueOf((String) v.get("lenguaje")), v, "texto");
            }
            case CUBO -> comprobar(Lenguaje.MDX, v, "texto");
            case PRONOSTICO -> {
                for (int i = 1; i <= 3; i++) entre(v, "coeficiente_" + i, -1, 1);
                new Filtro(Frecuencia.valueOf((String) v.get("frecuencia")), (LocalDate) v.get("desde"), (LocalDate) v.get("hasta"),
                        (Long) v.get("departamento"), (Long) v.get("empleado"));
            }
            case SERVIDOR_ARCHIVOS -> entre(v, "puerto", 1, 65_535);
            case TRANSFERENCIA -> Transferencias.comprobar(v);
            case EMPLEADO, VISION, ANALISIS -> { }
        }
    }

    private void comprobar(Lenguaje lenguaje, Map<String, Object> v, String campo) {
        try {
            programas.comprobar(lenguaje, (String) v.get(campo));
        } catch (ErrorFormula e) {
            throw new ErrorUso("Hay un error en «" + campo + "». " + e.getMessage());
        }
    }

    private static void ordenados(Map<String, Object> v, String menor, String mayor, String mensaje) {
        if (v.get(menor) instanceof BigDecimal a && v.get(mayor) instanceof BigDecimal b && a.compareTo(b) >= 0)
            throw new ErrorUso(mensaje);
    }

    private static void entre(Map<String, Object> v, String nombre, int minimo, int maximo) {
        if (v.get(nombre) instanceof BigDecimal n
                && (n.compareTo(BigDecimal.valueOf(minimo)) < 0 || n.compareTo(BigDecimal.valueOf(maximo)) > 0))
            throw new ErrorUso("«" + nombre + "» tiene que estar entre " + minimo + " y " + maximo);
    }

    static ErrorUso noExiste() {
        return new ErrorUso("Esa ficha ya no existe");
    }
}
