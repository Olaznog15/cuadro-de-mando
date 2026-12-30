package cuadro.web;

import cuadro.util.ErrorUso;
import cuadro.util.Json;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

/** Servicio SOAP para los programas que no pueden usar la API directamente. Cada operación hace lo mismo que una ruta de la API. */
final class Soap extends HttpServlet {
    private static final long serialVersionUID = 1L;
    private static final String SOBRE = "http://schemas.xmlsoap.org/soap/envelope/";
    private static final String PROPIO = "urn:cuadro-de-mando";
    private static final int CUERPO_MAXIMO = 1024 * 1024;

    /** @param datos los que recibe, con «?» los que pueden faltar */
    private record Operacion(String nombre, String ruta, List<String> datos) {}

    private static final List<Operacion> OPERACIONES = List.of(
            new Operacion("opciones", "GET /opciones", List.of()),
            new Operacion("informe", "GET /informe", List.of("vision", "frecuencia", "desde", "hasta", "departamento?", "empleado?")),
            new Operacion("medir", "POST /mediciones", List.of("kpi", "frecuencia", "fecha", "departamento?", "empleado?", "objetivo", "real")),
            new Operacion("enviarCorreo", "POST /correo/enviar", List.of("para", "asunto", "texto")),
            new Operacion("hacerTarea", "POST /tareas/hacer", List.of("id")));

    private final transient Api api;

    Soap(Api api) {
        this.api = api;
    }

    /** La descripción del servicio. No lleva ningún dato, así que no hace falta clave. */
    @Override
    protected void doGet(HttpServletRequest pet, HttpServletResponse res) throws IOException {
        responder(res, HttpServletResponse.SC_OK, wsdl(pet.getRequestURL().toString()));
    }

    @Override
    protected void doPost(HttpServletRequest pet, HttpServletResponse res) throws IOException {
        try {
            Element pedida = leer(pet.getInputStream().readNBytes(CUERPO_MAXIMO));
            Operacion o = OPERACIONES.stream().filter(x -> x.nombre().equals(pedida.getLocalName())).findFirst().orElseThrow(() -> new ErrorUso("No existe esa operación"));
            Map<String, Object> valores = new LinkedHashMap<>();
            for (Element dato : hijos(pedida)) valores.put(dato.getLocalName(), dato.getTextContent().strip());
            Object respuesta = api.hacer(o.ruta(), pet, () -> new Datos(valores));
            responder(res, HttpServletResponse.SC_OK, sobre(x -> {
                x.writeStartElement(o.nombre() + "Respuesta");
                x.writeDefaultNamespace(PROPIO);
                escribir(x, Json.leerObjeto(Json.escribir(respuesta)));
                x.writeEndElement();
            }));
        } catch (Api.SinAcceso e) {
            fallo(res, e.codigo, "Sin permiso");
        } catch (ErrorUso e) {
            fallo(res, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, e.getMessage());
        } catch (RuntimeException e) {
            log("Fallo en el servicio SOAP", e);
            fallo(res, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Ha ocurrido un error inesperado. Los detalles están en el registro del programa.");
        }
    }

    private static Element leer(byte[] xml) throws IOException {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newDefaultNSInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            var lector = f.newDocumentBuilder();
            lector.setErrorHandler(null);
            Element sobre = lector.parse(new ByteArrayInputStream(xml)).getDocumentElement();
            return hijos(sobre).stream().filter(e -> "Body".equals(e.getLocalName())).flatMap(e -> hijos(e).stream()).findFirst()
                    .orElseThrow(() -> new ErrorUso("El mensaje no lleva ninguna operación"));
        } catch (SAXException e) {
            throw new ErrorUso("El mensaje no es XML válido");
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<Element> hijos(Element e) {
        List<Element> hijos = new java.util.ArrayList<>();
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) if (n instanceof Element h) hijos.add(h);
        return hijos;
    }

    private static void fallo(HttpServletResponse res, int codigo, String mensaje) throws IOException {
        responder(res, codigo, sobre(x -> {
            x.writeStartElement("soap", "Fault", SOBRE);
            escribir(x, Map.of("faultcode", "soap:Server"));
            escribir(x, Map.of("faultstring", mensaje));
            x.writeEndElement();
        }));
    }

    private static void responder(HttpServletResponse res, int codigo, String xml) throws IOException {
        res.setStatus(codigo);
        res.setHeader("Cache-Control", "no-store");
        res.setContentType("text/xml");
        res.setCharacterEncoding("UTF-8");
        res.getWriter().write(xml);
    }

    @FunctionalInterface
    private interface Contenido {
        void escribir(XMLStreamWriter x) throws XMLStreamException;
    }

    private static String sobre(Contenido contenido) {
        return xml(x -> {
            x.writeStartElement("soap", "Envelope", SOBRE);
            x.writeNamespace("soap", SOBRE);
            x.writeStartElement("soap", "Body", SOBRE);
            contenido.escribir(x);
        });
    }

    private static String xml(Contenido contenido) {
        StringWriter texto = new StringWriter();
        try {
            XMLStreamWriter x = XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(texto);
            x.writeStartDocument("UTF-8", "1.0");
            contenido.escribir(x);
            x.writeEndDocument(); // cierra lo que quede abierto
            x.close();
            return texto.toString();
        } catch (XMLStreamException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Un mapa son elementos con su nombre; una lista, elementos «elemento»; lo que no hay, un elemento vacío. */
    private static void escribir(XMLStreamWriter x, Object valor) throws XMLStreamException {
        switch (valor) {
            case null -> { }
            case Map<?, ?> mapa -> {
                for (var e : mapa.entrySet()) {
                    x.writeStartElement(e.getKey().toString());
                    escribir(x, e.getValue());
                    x.writeEndElement();
                }
            }
            case List<?> lista -> {
                for (Object o : lista) escribir(x, Map.of("elemento", o == null ? "" : o));
            }
            case java.math.BigDecimal n -> x.writeCharacters(n.toPlainString());
            default -> x.writeCharacters(valor.toString().replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\uFFFE\\uFFFF]", "")); // no caben en XML
        }
    }

    private static String wsdl(String direccion) {
        StringBuilder tipos = new StringBuilder();
        StringBuilder mensajes = new StringBuilder();
        StringBuilder puerto = new StringBuilder();
        StringBuilder enlace = new StringBuilder();
        for (Operacion o : OPERACIONES) {
            tipos.append("<xs:element name=\"%s\"><xs:complexType><xs:sequence>".formatted(o.nombre()));
            for (String d : o.datos()) tipos.append("<xs:element name=\"%s\" type=\"xs:string\"%s/>".formatted(d.replace("?", ""), d.endsWith("?") ? " minOccurs=\"0\"" : ""));
            tipos.append("</xs:sequence></xs:complexType></xs:element><xs:element name=\"%sRespuesta\"><xs:complexType><xs:sequence>".formatted(o.nombre()))
                    .append("<xs:any minOccurs=\"0\" maxOccurs=\"unbounded\" processContents=\"skip\"/></xs:sequence></xs:complexType></xs:element>\n");
            mensajes.append("<message name=\"%1$s\"><part name=\"datos\" element=\"p:%1$s\"/></message><message name=\"%1$sRespuesta\"><part name=\"datos\" element=\"p:%1$sRespuesta\"/></message>\n".formatted(o.nombre()));
            puerto.append("<operation name=\"%1$s\"><input message=\"p:%1$s\"/><output message=\"p:%1$sRespuesta\"/></operation>\n".formatted(o.nombre()));
            enlace.append("<operation name=\"%s\"><s:operation soapAction=\"\"/><input><s:body use=\"literal\"/></input><output><s:body use=\"literal\"/></output></operation>\n".formatted(o.nombre()));
        }
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <definitions name="CuadroDeMando" targetNamespace="%1$s" xmlns="http://schemas.xmlsoap.org/wsdl/" xmlns:s="http://schemas.xmlsoap.org/wsdl/soap/" xmlns:p="%1$s" xmlns:xs="http://www.w3.org/2001/XMLSchema">
                <types><xs:schema targetNamespace="%1$s" elementFormDefault="qualified">
                %2$s</xs:schema></types>
                %3$s<portType name="Cuadro">
                %4$s</portType>
                <binding name="CuadroSoap" type="p:Cuadro"><s:binding style="document" transport="http://schemas.xmlsoap.org/soap/http"/>
                %5$s</binding>
                <service name="CuadroDeMando"><port name="Cuadro" binding="p:CuadroSoap"><s:address location="%6$s"/></port></service>
                </definitions>
                """.formatted(PROPIO, tipos, mensajes, puerto, enlace, direccion);
    }
}
