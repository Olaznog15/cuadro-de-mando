package cuadro.cuadromando;

import cuadro.calculo.Agregacion;
import cuadro.calculo.Calculadora;
import cuadro.calculo.Formula;
import cuadro.calculo.Frecuencia;
import cuadro.calculo.Medicion;
import cuadro.calculo.Puntuacion;
import cuadro.calculo.Valoracion;
import cuadro.cuadromando.Informe.Color;
import cuadro.cuadromando.Informe.Detalle;
import cuadro.cuadromando.Informe.Nodo;
import cuadro.cuadromando.Informe.Periodo;
import cuadro.datos.Base;
import cuadro.programas.Lenguaje;
import cuadro.programas.Programas;
import cuadro.util.ErrorUso;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Lee el cuadro de mando de la base de datos, guarda mediciones y calcula el informe. */
public final class CuadroMando {
    static final String MEDICION = "MEDICION";

    public record Opcion(long id, String nombre) {}

    public record Empleado(long id, String nombre, String cargo, List<Long> departamentos) {}

    /** Departamento con su situación en el mapa. */
    public record Lugar(long id, String nombre, String direccion, BigDecimal latitud, BigDecimal longitud) {}

    public record KpiMedible(long id, String nombre, List<Long> departamentos, List<Long> empleados) {}

    private record Fila(long id, long padre, String nombre, BigDecimal peso, BigDecimal objetivo,
            Detalle detalle) {}

    private record Kpi(Fila fila, String unidad, Lenguaje lenguaje, String formula, Agregacion agregacion, Lenguaje propia, String resumen, BigDecimal referencia, BigDecimal margen) {}

    private static final BigDecimal CIEN = BigDecimal.valueOf(100);
    private static final Color SIN_COLOR = new Color("#444444", "#eeeeee");

    private final Base base;
    private final Programas programas;

    public CuadroMando(Base base, Programas programas) {
        this.programas = programas;
        this.base = base;
    }

    public List<Opcion> visiones() {
        return opciones("vision");
    }

    public List<Opcion> departamentos() {
        return opciones("departamento");
    }

    public List<Opcion> empleados() {
        return opciones("empleado");
    }

    public List<Empleado> empleadosConCargo() {
        return base.consultar("""
                SELECT id, nombre, cargo, (SELECT group_concat(departamento) FROM empleado_departamento WHERE empleado = e.id)
                FROM empleado e ORDER BY nombre""", r -> new Empleado(r.getLong(1), r.getString(2), r.getString(3), ids(r.getString(4))));
    }

    public List<Lugar> lugares() {
        return base.consultar("SELECT id, nombre, direccion, latitud, longitud FROM departamento WHERE latitud IS NOT NULL ORDER BY nombre",
                r -> new Lugar(r.getLong(1), r.getString(2), r.getString(3), decimal(r.getString(4)), decimal(r.getString(5))));
    }

    /** KPI activos, con los departamentos y empleados que admiten mediciones propias. */
    public List<KpiMedible> kpis() {
        return base.consultar("""
                SELECT k.id, k.nombre,
                  (SELECT group_concat(departamento) FROM kpi_departamento WHERE kpi = k.id AND k.por_departamento = 1),
                  (SELECT group_concat(empleado) FROM kpi_empleado WHERE kpi = k.id AND k.por_empleado = 1)
                FROM kpi k WHERE k.activo = 1 ORDER BY k.nombre""",
                r -> new KpiMedible(r.getLong(1), r.getString(2), ids(r.getString(3)), ids(r.getString(4))));
    }

    private static List<Long> ids(String lista) {
        return lista == null ? List.of() : Stream.of(lista.split(",")).map(Long::valueOf).toList();
    }

    /** Guarda la medición del periodo que contiene la fecha; si ya existía, la sustituye. */
    public void medir(long kpi, Frecuencia frecuencia, LocalDate fecha, Long departamento, Long empleado,
            BigDecimal objetivo, BigDecimal real) {
        base.transaccion(() -> {
            Map<String, Object> valores = new LinkedHashMap<>();
            valores.put("kpi", kpi);
            valores.put("frecuencia", frecuencia);
            valores.put("fecha", frecuencia.inicio(fecha));
            valores.put("departamento", departamento);
            valores.put("empleado", empleado);
            valores.put("objetivo", objetivo);
            valores.put("real", real);
            Map<String, Object> v = programas.alGuardar("ANTES", MEDICION, valores);
            if (!(v.get("objetivo") instanceof BigDecimal o) || !(v.get("real") instanceof BigDecimal r)) throw Fichas.valorNoValido("objetivo");
            guardarMedicion(kpi, frecuencia, fecha, departamento, empleado, o, r);
            valores.put("objetivo", o);
            valores.put("real", r);
            return programas.alGuardar("DESPUES", MEDICION, valores);
        });
    }

    private void guardarMedicion(long kpi, Frecuencia frecuencia, LocalDate fecha, Long departamento, Long empleado, BigDecimal objetivo, BigDecimal real) {
        if (departamento != null && empleado != null)
            throw new ErrorUso("Elige un departamento o un empleado, no los dos");
        comprobarExiste("kpi", kpi);
        if (departamento != null) comprobarAsignado(kpi, "departamento", departamento);
        if (empleado != null) comprobarAsignado(kpi, "empleado", empleado);
        base.ejecutar("""
                INSERT INTO medicion (kpi, frecuencia, fecha, departamento, empleado, objetivo, real)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (kpi, frecuencia, fecha, ifnull(departamento, 0), ifnull(empleado, 0))
                DO UPDATE SET objetivo = excluded.objetivo, real = excluded.real""",
                kpi, frecuencia, frecuencia.inicio(fecha), departamento, empleado, objetivo, real);
    }

    public Informe informe(long vision, Filtro filtro) {
        return base.transaccion(() -> calcular(vision, filtro)); // todas las lecturas ven los mismos datos
    }

    private Informe calcular(long vision, Filtro filtro) {
        Fila raiz = base.consultar("SELECT nombre, contenido FROM vision WHERE id = ?",
                r -> new Fila(vision, 0, r.getString(1), CIEN, null, detalle(r.getString(2), null)), vision)
                .stream().findFirst().orElseThrow(() -> new ErrorUso("No existe esa visión"));
        TreeMap<Integer, Color> colores = new TreeMap<>();
        base.consultar("SELECT desde, texto, fondo FROM color",
                r -> colores.put(r.getInt(1), new Color(r.getString(2), r.getString(3))));
        List<String> columnas = filtro.frecuencia().columnas(filtro.desde(), filtro.hasta());
        Map<Long, List<Medicion>> mediciones = mediciones(vision, filtro);

        Map<Long, List<Nodo>> kpis = kpis(vision, filtro).stream().collect(Collectors.groupingBy(k -> k.fila().padre(),
                Collectors.mapping(k -> nodoKpi(k, mediciones.getOrDefault(k.fila().id(), List.of()), columnas,
                        filtro.frecuencia(), colores), Collectors.toList())));
        Map<Long, List<Nodo>> objetivos = agrupar(filas("""
                SELECT o.id, o.perspectiva, o.nombre, o.peso, o.objetivo, o.minimo, o.descripcion FROM objetivo o
                JOIN perspectiva p ON p.id = o.perspectiva WHERE p.vision = ? ORDER BY o.id""", vision),
                kpis, columnas, colores, filtro);
        List<Nodo> perspectivas = agrupar(filas("""
                SELECT id, vision, nombre, peso, objetivo, minimo, descripcion FROM perspectiva WHERE vision = ? ORDER BY id""", vision),
                objetivos, columnas, colores, filtro).getOrDefault(vision, List.of());
        return new Informe(columnas, nodoGrupo(raiz, perspectivas, columnas, colores));
    }

    /** Con un filtro, los niveles sin ningún KPI asignado no aparecen. */
    private static Map<Long, List<Nodo>> agrupar(List<Fila> filas, Map<Long, List<Nodo>> hijos, List<String> columnas,
            TreeMap<Integer, Color> colores, Filtro filtro) {
        boolean filtrado = filtro.departamento() != null || filtro.empleado() != null;
        return filas.stream().filter(f -> !filtrado || hijos.containsKey(f.id())).collect(Collectors.groupingBy(Fila::padre,
                Collectors.mapping(f -> nodoGrupo(f, hijos.getOrDefault(f.id(), List.of()), columnas, colores),
                        Collectors.toList())));
    }

    private static Nodo nodoGrupo(Fila f, List<Nodo> hijos, List<String> columnas, TreeMap<Integer, Color> colores) {
        Map<String, Periodo> periodos = new LinkedHashMap<>();
        for (String c : columnas) periodos.put(c, periodo(ponderar(hijos, h -> h.periodos().get(c).puntuacion()), colores));
        Puntuacion p = ponderar(hijos, Nodo::puntuacion);
        Valoracion valoracion = valorar(p, f.objetivo(), Valoracion.Criterio.MAYOR_MEJOR, BigDecimal.ZERO);
        return new Nodo(f.id(), f.nombre(), f.peso(), f.objetivo(), "", p, color(p, colores), valoracion, periodos, f.detalle(), hijos);
    }

    private static Puntuacion ponderar(List<Nodo> hijos, Function<Nodo, Puntuacion> puntuacion) {
        return Calculadora.ponderar(hijos.stream()
                .map(h -> new Calculadora.Parte(h.peso(), puntuacion.apply(h))).toList());
    }

    private Nodo nodoKpi(Kpi k, List<Medicion> mediciones, List<String> columnas, Frecuencia frecuencia,
            TreeMap<Integer, Color> colores) {
        Fila f = k.fila();
        Map<String, Object> datos = Map.of("nombre", f.nombre(), "unidad", k.unidad(), "peso", f.peso(), "maximo", f.detalle().maximo(),
                "objetivo", f.objetivo(), "minimo", f.detalle().minimo());
        Formula formula = programas.formula(k.lenguaje(), k.formula(), Map.of("kpi", datos));
        Function<List<Medicion>, Puntuacion> calcular = ms -> Calculadora.kpi(formula, k.propia() != null || k.agregacion().usaFormula(), ms,
                valores -> k.propia() == null ? k.agregacion().aplicar(valores)
                        : programas.resumir(k.propia(), k.resumen(), valores, ms, Map.of("kpi", datos, "frecuencia", frecuencia)));
        Map<String, List<Medicion>> porColumna = mediciones.stream()
                .collect(Collectors.groupingBy(m -> frecuencia.columna(m.fecha())));
        Map<String, Periodo> periodos = new LinkedHashMap<>();
        for (String c : columnas)
            periodos.put(c, periodo(calcular.apply(porColumna.getOrDefault(c, List.of())), colores));
        Puntuacion p = calcular.apply(mediciones);
        Valoracion valoracion = valorar(p, k.referencia(), f.detalle().criterio(), k.margen());
        return new Nodo(f.id(), f.nombre(), f.peso(), f.objetivo(), k.unidad(), p, color(p, colores), valoracion, periodos,
                f.detalle(), List.of());
    }

    private static Valoracion valorar(Puntuacion p, BigDecimal referencia, Valoracion.Criterio criterio, BigDecimal margen) {
        return p.tieneValor() && referencia != null ? Valoracion.de(p.valor(), referencia, criterio, margen) : null;
    }

    Formula compilar(String lenguaje, String texto) {
        return programas.formula(Lenguaje.valueOf(lenguaje), texto, Map.of());
    }

    private static Periodo periodo(Puntuacion p, TreeMap<Integer, Color> colores) {
        return new Periodo(p, color(p, colores));
    }

    /** Como en bamboobsc, el color depende de la parte entera: 59,9 usa el color de 59. */
    private static Color color(Puntuacion p, TreeMap<Integer, Color> colores) {
        if (!p.tieneValor()) return SIN_COLOR;
        var tramo = colores.floorEntry(p.valor().setScale(0, java.math.RoundingMode.FLOOR)
                .min(BigDecimal.valueOf(Integer.MAX_VALUE)).max(BigDecimal.valueOf(Integer.MIN_VALUE)).intValue());
        return (tramo == null ? colores.firstEntry() : tramo).getValue();
    }

    private List<Kpi> kpis(long vision, Filtro filtro) {
        return base.consultar("""
                SELECT k.id, k.objetivo_estrategico, k.nombre, k.peso, k.objetivo, k.minimo, k.unidad, k.agregacion,
                       k.criterio, k.comparar_con, k.margen, k.maximo, k.descripcion, f.lenguaje, f.texto, f.nombre AS formula,
                       a.nombre AS propia, a.lenguaje AS lenguaje_propia, a.texto AS resumen
                FROM kpi k
                JOIN formula f ON f.id = k.formula
                LEFT JOIN agregacion a ON a.id = k.agregacion_propia
                JOIN objetivo o ON o.id = k.objetivo_estrategico
                JOIN perspectiva p ON p.id = o.perspectiva
                WHERE p.vision = ?1 AND k.activo = 1
                  AND (?2 IS NULL OR EXISTS (SELECT 1 FROM kpi_departamento d WHERE d.kpi = k.id AND d.departamento = ?2))
                  AND (?3 IS NULL OR EXISTS (SELECT 1 FROM kpi_empleado e WHERE e.kpi = k.id AND e.empleado = ?3))
                ORDER BY k.id""",
                r -> new Kpi(new Fila(r.getLong(1), r.getLong(2), r.getString(3), decimal(r.getString(4)), decimal(r.getString(5)),
                                new Detalle(r.getString("descripcion"), decimal(r.getString("maximo")), decimal(r.getString("minimo")),
                                        r.getString("formula"), r.getString(r.getString("propia") == null ? "agregacion" : "propia"),
                                        Valoracion.Criterio.valueOf(r.getString("criterio")))),
                        r.getString("unidad"), Lenguaje.valueOf(r.getString("lenguaje")), r.getString("texto"),
                        Agregacion.valueOf(r.getString("agregacion")), r.getString("propia") == null ? null : Lenguaje.valueOf(r.getString("lenguaje_propia")), r.getString("resumen"),
                        decimal(r.getString(r.getString("comparar_con").equals("MINIMO") ? "minimo" : "objetivo")),
                        decimal(r.getString("margen"))),
                vision, filtro.departamento(), filtro.empleado());
    }

    private Map<Long, List<Medicion>> mediciones(long vision, Filtro filtro) {
        Frecuencia frecuencia = filtro.frecuencia();
        Map<Long, List<Medicion>> porKpi = new LinkedHashMap<>();
        base.consultar("""
                SELECT m.kpi, m.fecha, m.objetivo, m.real FROM medicion m
                JOIN kpi k ON k.id = m.kpi
                JOIN objetivo o ON o.id = k.objetivo_estrategico
                JOIN perspectiva p ON p.id = o.perspectiva
                WHERE p.vision = ? AND m.frecuencia = ? AND m.fecha BETWEEN ? AND ?
                  AND m.departamento IS ? AND m.empleado IS ?
                ORDER BY m.fecha""",
                r -> porKpi.computeIfAbsent(r.getLong(1), _ -> new ArrayList<>()).add(new Medicion(
                        LocalDate.parse(r.getString(2)), decimal(r.getString(3)), decimal(r.getString(4)))),
                vision, frecuencia, frecuencia.inicio(filtro.desde()), filtro.hasta(), filtro.departamento(), filtro.empleado());
        return porKpi;
    }

    private List<Fila> filas(String sql, long vision) {
        return base.consultar(sql, r -> new Fila(r.getLong(1), r.getLong(2), r.getString(3),
                decimal(r.getString(4)), decimal(r.getString(5)),
                detalle(r.getString("descripcion"), decimal(r.getString("minimo")))), vision);
    }

    private static Detalle detalle(String descripcion, BigDecimal minimo) {
        return new Detalle(descripcion, null, minimo, null, null, null);
    }

    private List<Opcion> opciones(String tabla) {
        return base.consultar("SELECT id, nombre FROM " + tabla + " ORDER BY nombre", r -> new Opcion(r.getLong(1), r.getString(2)));
    }

    /** Una medición de alguien que no tiene asignado el KPI no aparecería en ningún informe. */
    private void comprobarAsignado(long kpi, String tabla, long id) {
        if (base.consultar("""
                SELECT 1 FROM kpi_%1$s a JOIN kpi k ON k.id = a.kpi
                WHERE a.kpi = ? AND a.%1$s = ? AND k.por_%1$s = 1""".formatted(tabla), _ -> true, kpi, id).isEmpty())
            throw new ErrorUso("El KPI no admite mediciones de ese " + tabla);
    }

    private void comprobarExiste(String tabla, long id) {
        String nombre = tabla.equals("kpi") ? "KPI" : tabla;
        if (base.consultar("SELECT 1 FROM " + tabla + " WHERE id = ?", _ -> true, id).isEmpty()) throw new ErrorUso("No existe ese " + nombre);
    }

    private static BigDecimal decimal(String texto) {
        return new BigDecimal(texto);
    }
}
