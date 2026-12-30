package cuadro.codigo;

import freemarker.core.HTMLOutputFormat;
import freemarker.core.TemplateClassResolver;
import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateException;
import freemarker.template.TemplateExceptionHandler;
import java.io.IOException;
import java.io.StringWriter;
import java.util.Locale;
import java.util.Map;

/** Textos hechos con una plantilla de FreeMarker. Lo que se inserta se escribe como texto, nunca como HTML. */
final class Paginas {
    private static final Configuration OPCIONES = new Configuration(Configuration.VERSION_2_3_35);

    static {
        OPCIONES.setOutputFormat(HTMLOutputFormat.INSTANCE);
        OPCIONES.setClassicCompatible(true); // un dato que falta queda en blanco
        OPCIONES.setNewBuiltinClassResolver(TemplateClassResolver.ALLOWS_NOTHING_RESOLVER);
        OPCIONES.setLocale(Locale.ROOT);
        OPCIONES.setNumberFormat("0.##########");
        OPCIONES.setLogTemplateExceptions(false);
        OPCIONES.setTemplateExceptionHandler(TemplateExceptionHandler.RETHROW_HANDLER);
    }

    private Paginas() {}

    static Template preparar(String texto) throws IOException {
        return new Template("pagina", texto, OPCIONES);
    }

    static String hacer(String texto, Map<String, Object> variables) throws IOException, TemplateException {
        StringWriter escrito = new StringWriter();
        preparar(texto).process(variables, escrito);
        return escrito.toString();
    }
}
