package cuadro.codigo;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javax.sql.DataSource;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import mondrian.olap.Axis;
import mondrian.olap.Cell;
import mondrian.olap.Connection;
import mondrian.olap.Cube;
import mondrian.olap.Dimension;
import mondrian.olap.DriverManager;
import mondrian.olap.Hierarchy;
import mondrian.olap.Level;
import mondrian.olap.Member;
import mondrian.olap.MondrianProperties;
import mondrian.olap.Result;
import mondrian.olap.Util.PropertyList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

/** Cubos de datos descritos con un esquema de Mondrian y consultados con MDX. */
final class Cubos {
    private static final int LINEAS_MAXIMAS = 5_000;

    /** @param unico nombre con el que se usa en MDX */
    record Elemento(String nombre, String unico, List<Elemento> dentro) {}

    /** @param nivel cuántos hay por encima; @param conHijos si se puede abrir */
    record Miembro(String nombre, String unico, int nivel, boolean conHijos) {}

    record Celda(Object valor, String texto) {}

    /** @param cortada si había más filas o columnas de las que se enseñan */
    record Tabla(List<List<Miembro>> columnas, List<List<Miembro>> filas, List<List<Celda>> celdas, boolean cortada) {}

    static {
        MondrianProperties.instance().DisableCaching.set(true); // los datos cambian entre una consulta y otra
    }

    private Cubos() {}

    static void comprobar(String esquema) throws IOException, SAXException, ParserConfigurationException {
        DocumentBuilderFactory lector = DocumentBuilderFactory.newInstance();
        lector.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var constructor = lector.newDocumentBuilder();
        constructor.setErrorHandler(null);
        String raiz = constructor.parse(new InputSource(new StringReader(esquema))).getDocumentElement().getTagName();
        if (!raiz.equals("Schema")) throw new IllegalArgumentException("El esquema tiene que empezar por <Schema>");
    }

    /** @param consulta en MDX; null para saber qué cubos, dimensiones y medidas hay; @param idioma para escribir los números */
    @SuppressWarnings("deprecation") // la otra forma de consultar solo existe en olap4j
    static Object hacer(String esquema, String consulta, String idioma, DataSource origen) {
        PropertyList opciones = new PropertyList();
        opciones.put("Provider", "mondrian");
        opciones.put("CatalogContent", esquema);
        opciones.put("Locale", idioma.replace('-', '_'));
        opciones.put("UseSchemaPool", "false");
        Connection conexion = DriverManager.getConnection(opciones, null, origen);
        try {
            if (consulta == null) return Stream.of(conexion.getSchema().getCubes()).map(c -> describir(c, conexion)).toList();
            return tabla(conexion.execute(conexion.parseQuery(consulta)));
        } finally {
            conexion.close();
        }
    }

    private static Elemento describir(Cube cubo, Connection conexion) {
        var lector = cubo.getSchemaReader(conexion.getRole()).withLocus();
        List<Elemento> dentro = new ArrayList<>();
        for (Dimension d : cubo.getDimensions())
            for (Hierarchy h : d.getHierarchies()) {
                List<Elemento> suyos = new ArrayList<>();
                for (Level n : h.getLevels()) {
                    if (d.isMeasures()) for (Member m : lector.getLevelMembers(n, true)) suyos.add(new Elemento(m.getCaption(), m.getUniqueName(), List.of()));
                    else if (!n.isAll()) suyos.add(new Elemento(n.getCaption(), n.getUniqueName(), List.of()));
                }
                dentro.add(new Elemento(d.getHierarchies().length == 1 ? d.getCaption() : h.getCaption(), h.getUniqueName(), suyos));
            }
        return new Elemento(cubo.getName(), "[" + cubo.getName() + "]", dentro);
    }

    private static Tabla tabla(Result r) {
        Axis[] ejes = r.getAxes();
        if (ejes.length > 2) throw new IllegalArgumentException("La consulta solo puede tener filas y columnas");
        List<List<Miembro>> columnas = ejes.length > 0 ? eje(ejes[0]) : List.of(List.of());
        List<List<Miembro>> filas = ejes.length > 1 ? eje(ejes[1]) : List.of(List.of());
        List<List<Celda>> celdas = new ArrayList<>();
        for (int f = 0; f < filas.size(); f++) {
            List<Celda> fila = new ArrayList<>();
            for (int c = 0; c < columnas.size(); c++) {
                int[] sitio = {c, f};
                Cell celda = r.getCell(ejes.length == 2 ? sitio : ejes.length == 1 ? new int[] {c} : new int[0]);
                if (celda.isError()) throw new IllegalArgumentException(celda.getFormattedValue());
                fila.add(new Celda(Hijo.saliente(celda.isNull() ? null : celda.getValue(), 0), celda.getFormattedValue()));
            }
            celdas.add(fila);
        }
        boolean cortada = Stream.of(ejes).anyMatch(e -> e.getPositions().size() > LINEAS_MAXIMAS);
        return new Tabla(columnas, filas, celdas, cortada);
    }

    private static List<List<Miembro>> eje(Axis eje) {
        return eje.getPositions().stream().limit(LINEAS_MAXIMAS).map(p -> p.stream()
                .map(m -> new Miembro(m.getCaption(), m.getUniqueName(), m.getDepth(), !m.isMeasure() && m.getLevel().getChildLevel() != null)).toList()).toList();
    }
}
