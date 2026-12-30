package cuadro.flowable;

import cuadro.util.ErrorUso;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Set;
import java.util.regex.Pattern;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Attr;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

/**
 * Comprueba un archivo BPMN antes de instalarlo.
 *
 * <p>BPMN permite incluir programas. Como el archivo puede venir de cualquiera, solo se admiten tareas de personas,
 * caminos y condiciones que comparan un dato con un texto.
 */
final class LectorBpmn {
    private static final String BPMN = "http://www.omg.org/spec/BPMN/20100524/MODEL";
    private static final Set<String> DIBUJO = Set.of("http://www.omg.org/spec/BPMN/20100524/DI",
            "http://www.omg.org/spec/DD/20100524/DC", "http://www.omg.org/spec/DD/20100524/DI");
    private static final Set<String> ADMITIDOS = Set.of("definitions", "process", "startEvent", "endEvent", "userTask",
            "exclusiveGateway", "parallelGateway", "inclusiveGateway", "sequenceFlow", "conditionExpression", "incoming", "outgoing",
            "dataObject", "itemDefinition", "documentation", "extensionElements", "textAnnotation", "text", "association",
            "collaboration", "participant", "laneSet", "lane", "flowNodeRef");
    private static final String COMPARACION = "\\w+\\s*(==|!=)\\s*(\"[^\"$#{}]*\"|'[^'$#{}]*')";
    private static final Pattern EXPRESION = Pattern.compile(
            "\\s*\\$\\{\\s*(\\w+|" + COMPARACION + "(\\s*(&&|\\|\\|)\\s*" + COMPARACION + ")*)\\s*}\\s*");

    private LectorBpmn() {}

    static void comprobar(byte[] bpmn) {
        Element raiz = leer(bpmn);
        if (!BPMN.equals(raiz.getNamespaceURI()) || !raiz.getLocalName().equals("definitions")) throw new ErrorUso("El archivo no es un proceso BPMN 2.0");
        recorrer(raiz);
        if (raiz.getElementsByTagNameNS(BPMN, "process").getLength() != 1) throw new ErrorUso("El archivo tiene que contener un solo proceso");
        if (raiz.getElementsByTagNameNS(DIBUJO.stream().filter(d -> d.endsWith("BPMN/20100524/DI")).findFirst().orElseThrow(), "BPMNShape").getLength() == 0)
            throw new ErrorUso("El archivo no incluye el dibujo del proceso");
    }

    private static Element leer(byte[] bpmn) {
        try {
            DocumentBuilderFactory fabrica = DocumentBuilderFactory.newDefaultNSInstance();
            fabrica.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            fabrica.setCoalescing(true);
            var lector = fabrica.newDocumentBuilder();
            lector.setErrorHandler(null);
            return lector.parse(new ByteArrayInputStream(bpmn)).getDocumentElement();
        } catch (SAXException e) {
            throw new ErrorUso("El archivo no es un proceso BPMN 2.0");
        } catch (IOException | ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void recorrer(Element elemento) {
        String nombre = elemento.getLocalName();
        boolean valorInicial = nombre.equals("value") && elemento.getParentNode().getLocalName().equals("extensionElements");
        if (!DIBUJO.contains(elemento.getNamespaceURI()) && !(BPMN.equals(elemento.getNamespaceURI()) && ADMITIDOS.contains(nombre)) && !valorInicial)
            throw new ErrorUso("El proceso usa «" + nombre + "», que no se admite. Solo puede tener tareas de personas, caminos y condiciones");
        var atributos = elemento.getAttributes();
        for (int i = 0; i < atributos.getLength(); i++) comprobarTexto(((Attr) atributos.item(i)).getValue());
        for (Node hijo = elemento.getFirstChild(); hijo != null; hijo = hijo.getNextSibling()) {
            if (hijo instanceof Element e) recorrer(e);
            else if (hijo.getNodeType() == Node.TEXT_NODE) comprobarTexto(hijo.getNodeValue());
        }
    }

    private static void comprobarTexto(String texto) {
        if ((texto.contains("${") || texto.contains("#{")) && !EXPRESION.matcher(texto).matches())
            throw new ErrorUso("El proceso usa una condición que no se admite: " + texto.strip());
    }
}
