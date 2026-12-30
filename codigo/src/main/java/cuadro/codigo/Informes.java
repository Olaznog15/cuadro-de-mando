package cuadro.codigo;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.sf.jasperreports.engine.DefaultJasperReportsContext;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRParameter;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.SimpleJasperReportsContext;
import net.sf.jasperreports.engine.fill.JRParameterDefaultValuesEvaluator;
import net.sf.jasperreports.repo.FileRepositoryPersistenceServiceFactory;
import net.sf.jasperreports.repo.FileRepositoryService;
import net.sf.jasperreports.repo.PersistenceServiceFactory;
import net.sf.jasperreports.repo.RepositoryService;

/** Informes en PDF a partir de un diseño de JasperReports (.jrxml). */
final class Informes {
    private static final String DISENO = ".jrxml";

    /** Clases de parámetro que se pueden preguntar, y cómo se leen de un texto. */
    private static final Map<Class<?>, Function<String, Object>> LECTURA = Map.ofEntries(
            Map.entry(String.class, s -> s), Map.entry(Boolean.class, Boolean::valueOf), Map.entry(Integer.class, Integer::valueOf),
            Map.entry(Long.class, Long::valueOf), Map.entry(Double.class, Double::valueOf), Map.entry(Float.class, Float::valueOf),
            Map.entry(BigDecimal.class, BigDecimal::new), Map.entry(Number.class, BigDecimal::new),
            Map.entry(Date.class, s -> fecha(s)), Map.entry(Timestamp.class, s -> fecha(s)),
            Map.entry(java.sql.Date.class, s -> java.sql.Date.valueOf(LocalDate.parse(s))));

    /** @param clase FECHA, CASILLA, NUMERO o TEXTO */
    record Parametro(String nombre, String descripcion, String clase, String inicial) {}

    static {
        DefaultJasperReportsContext.getInstance().setProperty("net.sf.jasperreports.awt.ignore.missing.font", "true");
    }

    private Informes() {}

    static JasperReport preparar(String texto) throws JRException {
        return JasperCompileManager.compileReport(new ByteArrayInputStream(texto.getBytes(StandardCharsets.UTF_8)));
    }

    /** Lo que hay que preguntar antes de hacer el informe. */
    static List<Parametro> parametros(String texto) throws JRException {
        JasperReport informe = preparar(texto);
        Map<String, Object> iniciales = JRParameterDefaultValuesEvaluator.evaluateParameterDefaultValues(informe, new HashMap<>());
        List<Parametro> todos = new ArrayList<>();
        for (JRParameter p : informe.getParameters()) {
            if (p.isSystemDefined() || !p.isForPrompting() || !LECTURA.containsKey(p.getValueClass())) continue;
            Object inicial = iniciales.get(p.getName());
            todos.add(new Parametro(p.getName(), p.getDescription() == null ? "" : p.getDescription(), clase(p.getValueClass()),
                    inicial == null ? "" : inicial instanceof Date d ? new java.sql.Date(d.getTime()).toString() : inicial.toString()));
        }
        return todos;
    }

    /**
     * @param archivos imágenes y otros diseños, que se usan por su nombre; de cada .jrxml sale un .jasper
     * @return el PDF, en Base64
     */
    static String pdf(String texto, Map<String, String> valores, Map<String, String> archivos, Connection conexion) throws JRException, IOException {
        JasperReport informe = preparar(texto);
        Map<String, Object> leidos = new HashMap<>();
        for (JRParameter p : informe.getParameters()) {
            String valor = valores.getOrDefault(p.getName(), "");
            if (!p.isSystemDefined() && !valor.isEmpty() && LECTURA.containsKey(p.getValueClass()))
                leidos.put(p.getName(), LECTURA.get(p.getValueClass()).apply(valor));
        }
        Path carpeta = Files.createTempDirectory("informe");
        try {
            for (var a : archivos.entrySet()) {
                Path archivo = carpeta.resolve(Path.of(a.getKey()).getFileName());
                byte[] contenido = Base64.getDecoder().decode(a.getValue());
                Files.write(archivo, contenido);
                String nombre = archivo.toString();
                if (nombre.endsWith(DISENO)) JasperCompileManager.compileReportToFile(nombre, nombre.substring(0, nombre.length() - DISENO.length()) + ".jasper");
            }
            var contexto = new SimpleJasperReportsContext(DefaultJasperReportsContext.getInstance());
            contexto.setExtensions(RepositoryService.class, List.of(new FileRepositoryService(contexto, carpeta.toString(), true)));
            contexto.setExtensions(PersistenceServiceFactory.class, List.of(FileRepositoryPersistenceServiceFactory.getInstance()));
            var hecho = JasperFillManager.getInstance(contexto).fill(informe, leidos, conexion);
            return Base64.getEncoder().encodeToString(JasperExportManager.getInstance(contexto).exportToPdf(hecho));
        } finally {
            try (var todos = Files.list(carpeta)) {
                for (Path archivo : todos.toList()) Files.delete(archivo);
            }
            Files.delete(carpeta);
        }
    }

    private static String clase(Class<?> tipo) {
        if (tipo == Boolean.class) return "CASILLA";
        if (Date.class.isAssignableFrom(tipo)) return "FECHA";
        return Number.class.isAssignableFrom(tipo) ? "NUMERO" : "TEXTO";
    }

    private static Timestamp fecha(String texto) {
        return Timestamp.valueOf(LocalDate.parse(texto).atStartOfDay());
    }
}
