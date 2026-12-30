package cuadro.cuadromando;

import cuadro.calculo.ErrorFormula;
import cuadro.consultas.Consultas;
import cuadro.datos.Base;
import cuadro.programas.Interprete;
import cuadro.programas.Interprete.Acceso;
import cuadro.programas.Interprete.Resultado;
import cuadro.programas.Lenguaje;
import cuadro.programas.Programas;
import cuadro.util.ErrorUso;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Usa lo que ha diseñado quien administra: informes en PDF, formularios, cubos y análisis guardados. */
public final class Disenos {
    /** @param cubo solo en los análisis */
    public record Diseno(long id, String nombre, String descripcion, Long cubo) {}

    /** @param nombre del archivo */
    public record Pdf(String nombre, byte[] bytes) {}

    /** @param mensaje lo que contesta el programa, vacío si nada */
    public record Pagina(String html, String mensaje) {}

    private record Guardado(String nombre, Long fuente, String texto) {}

    private final Base base;
    private final Consultas consultas;
    private final Interprete interprete;
    private final boolean todos;

    /** Solo ve lo que es para todas las cuentas. */
    public Disenos(Base base, Consultas consultas, Interprete interprete) {
        this(base, consultas, interprete, false);
    }

    private Disenos(Base base, Consultas consultas, Interprete interprete, boolean todos) {
        this.base = base;
        this.consultas = consultas;
        this.interprete = interprete;
        this.todos = todos;
    }

    /** Los mismos, para quien los administra. */
    public Disenos conTodos() {
        return new Disenos(base, consultas, interprete, true);
    }

    public List<Diseno> listar(Ficha ficha) {
        if (!ficha.disenada()) throw new ErrorUso("Opción no válida en «tipo»");
        return base.consultar("SELECT id, nombre, descripcion, %s FROM %s WHERE para_todos >= ? ORDER BY nombre".formatted(ficha == Ficha.ANALISIS ? "cubo" : "NULL", ficha.tabla()),
                r -> new Diseno(r.getLong(1), r.getString(2), r.getString(3), r.getObject(4) == null ? null : r.getLong(4)), minimo());
    }

    /** Lo que hay que preguntar antes de hacer un informe. */
    public Object parametros(long plantilla) {
        return hacer(Lenguaje.JASPER, guardado(Ficha.PLANTILLA, plantilla), Map.of());
    }

    /** @param valores uno por cada parámetro, como texto */
    public Pdf pdf(long plantilla, Map<String, Object> valores) {
        Guardado g = guardado(Ficha.PLANTILLA, plantilla);
        Map<String, String> archivos = new HashMap<>();
        base.consultar("SELECT nombre, contenido FROM plantilla_archivo WHERE plantilla = ?",
                r -> archivos.put(r.getString(1), Base64.getEncoder().encodeToString(r.getBytes(2))), plantilla);
        String pdf = (String) hacer(Lenguaje.JASPER, g, Map.of("valores", valores, "archivos", archivos));
        return new Pdf(g.nombre() + ".pdf", Base64.getDecoder().decode(pdf));
    }

    /**
     * Hace el programa del formulario y después dibuja su página.
     *
     * @param accion nombre del botón pulsado, vacío al abrirlo
     * @param datos lo que hay escrito; el programa puede cambiarlo
     */
    public Pagina formulario(long id, String accion, Map<String, Object> datos) {
        record Partes(String pagina, Lenguaje lenguaje, String texto) {}
        Partes f = base.consultar("SELECT pagina, lenguaje, texto FROM formulario WHERE id = ? AND para_todos >= ?",
                r -> new Partes(r.getString(1), Lenguaje.valueOf(r.getString(2)), r.getString(3)), id, minimo()).stream().findFirst().orElseThrow(Fichas::noExiste);
        Map<String, Object> variables = new HashMap<>(Map.of("accion", accion, "datos", datos, "usuario", Programas.USUARIO.orElse("")));
        try {
            Resultado r = interprete.ejecutar(f.lenguaje(), f.texto(), variables, Acceso.COMPLETO);
            variables.putAll(r.variables());
            String html = (String) interprete.ejecutar(Lenguaje.FREEMARKER, f.pagina(), variables, Acceso.NINGUNO).valor();
            return new Pagina(html, r.valor() instanceof String s ? s : "");
        } catch (ErrorFormula e) {
            throw new ErrorUso(e.getMessage());
        }
    }

    /** Cubos, dimensiones y medidas que describe un esquema. */
    public Object estructura(long cubo) {
        return hacer(Lenguaje.MDX, guardado(Ficha.CUBO, cubo), Map.of());
    }

    /** @param idioma con el que se escriben los números */
    public Object analizar(long cubo, String mdx, String idioma) {
        if (mdx.isBlank()) throw new ErrorUso("Falta la consulta");
        return hacer(Lenguaje.MDX, guardado(Ficha.CUBO, cubo), Map.of("consulta", mdx, "idioma", idioma));
    }

    /** El texto MDX de un análisis guardado. */
    public String mdx(long analisis) {
        return base.consultar("SELECT texto FROM analisis WHERE id = ? AND para_todos >= ?", r -> r.getString(1), analisis, minimo())
                .stream().findFirst().orElseThrow(Fichas::noExiste);
    }

    private Object hacer(Lenguaje lenguaje, Guardado g, Map<String, ?> variables) {
        Map<String, Object> todas = new HashMap<>(variables);
        if (g.fuente() != null) todas.put("fuente", consultas.acceso(g.fuente()));
        try {
            return interprete.ejecutar(lenguaje, g.texto(), todas, Acceso.LECTURA).valor();
        } catch (ErrorFormula e) {
            throw new ErrorUso(e.getMessage());
        }
    }

    private Guardado guardado(Ficha ficha, long id) {
        return base.consultar("SELECT nombre, fuente, texto FROM " + ficha.tabla() + " WHERE id = ? AND para_todos >= ?",
                r -> new Guardado(r.getString(1), r.getObject(2) == null ? null : r.getLong(2), r.getString(3)), id, minimo())
                .stream().findFirst().orElseThrow(Fichas::noExiste);
    }

    private int minimo() {
        return todos ? 0 : 1;
    }
}
