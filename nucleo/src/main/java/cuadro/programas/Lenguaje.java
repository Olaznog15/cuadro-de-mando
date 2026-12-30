package cuadro.programas;

/**
 * SIMPLE es el de {@link cuadro.calculo.Expresion}. Los siguientes ejecutan código. Los tres últimos describen un documento:
 * JASPER da un PDF, FREEMARKER un texto y MDX una tabla sacada de un cubo.
 */
public enum Lenguaje {
    SIMPLE, GROOVY, BEANSHELL, PYTHON, R, JASPER, FREEMARKER, MDX;

    public boolean calcula() {
        return compareTo(JASPER) < 0;
    }
}
