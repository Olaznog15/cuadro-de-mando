package cuadro.cuadromando;

import static cuadro.cuadromando.Campo.casilla;
import static cuadro.cuadromando.Campo.clave;
import static cuadro.cuadromando.Campo.codigo;
import static cuadro.cuadromando.Campo.decimal;
import static cuadro.cuadromando.Campo.enlace;
import static cuadro.cuadromando.Campo.enlaces;
import static cuadro.cuadromando.Campo.fecha;
import static cuadro.cuadromando.Campo.fuente;
import static cuadro.cuadromando.Campo.opcion;
import static cuadro.cuadromando.Campo.parrafo;
import static cuadro.cuadromando.Campo.texto;

import cuadro.archivos.Conector;
import cuadro.archivos.Transferencias;
import cuadro.calculo.Agregacion;
import cuadro.calculo.Frecuencia;
import cuadro.calculo.Valoracion;
import cuadro.programas.Lenguaje;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** Lo que se puede crear y editar. Cada ficha es una tabla y cada campo, una columna con el mismo nombre. */
public enum Ficha {
    DEPARTAMENTO("DEP"), EMPLEADO("EMP"), VISION("VIS"), PERSPECTIVA("PER"), OBJETIVO("OBJ"), FORMULA("FOR"), TENDENCIA("TEN"), AGREGACION("AGR"), KPI("KPI"), PRONOSTICO("PRO"), PROGRAMA("PRG"),
    PLANTILLA("INF"), FORMULARIO("FRM"), CUBO("CUB"), ANALISIS("ANA"),
    SERVIDOR_ARCHIVOS("SRV"), TRANSFERENCIA("TRA");

    private static final List<String> CALCULAN = Stream.of(Lenguaje.values()).filter(Lenguaje::calcula).map(Enum::name).toList();
    private static final List<String> CODIGO = CALCULAN.stream().filter(l -> !l.equals(Lenguaje.SIMPLE.name())).toList();
    /** Lo que puede tener programas que se hacen al guardarlo. */
    private static final List<String> SOBRE = Stream.concat(Stream.of("", CuadroMando.MEDICION), Stream.of(values()).filter(f -> !f.administrada()).map(Enum::name)).toList();

    /** Comienzo de los códigos que se crean solos. */
    final String prefijo;

    Ficha(String prefijo) {
        this.prefijo = prefijo;
    }

    public List<Campo> campos() {
        return switch (this) {
            case DEPARTAMENTO -> List.of(texto("nombre"), parrafo("descripcion"), texto("direccion").opcional(),
                    decimal("latitud").opcional(), decimal("longitud").opcional(), enlaces("superior", DEPARTAMENTO));
            case EMPLEADO -> List.of(texto("nombre"), texto("cargo").opcional(), enlaces("departamento", DEPARTAMENTO),
                    enlaces("superior", EMPLEADO));
            case VISION -> List.of(texto("nombre"), parrafo("contenido"));
            case PERSPECTIVA -> List.of(enlace("vision", VISION), texto("nombre"), parrafo("descripcion"),
                    decimal("objetivo"), decimal("minimo"));
            case OBJETIVO -> List.of(enlace("perspectiva", PERSPECTIVA), texto("nombre"), parrafo("descripcion"),
                    decimal("objetivo"), decimal("minimo"));
            case FORMULA, TENDENCIA -> List.of(texto("nombre"), parrafo("descripcion"), opcion("lenguaje", CALCULAN), codigo("texto"));
            case AGREGACION -> List.of(texto("nombre"), parrafo("descripcion"), opcion("lenguaje", CODIGO), codigo("texto"));
            case PROGRAMA -> List.of(texto("nombre"), parrafo("descripcion"), opcion("lenguaje", CODIGO), codigo("texto"),
                    opcion("momento", List.of("", "ANTES", "DESPUES")).opcional(), opcion("sobre", SOBRE).opcional());
            case PLANTILLA, CUBO -> List.of(texto("nombre"), parrafo("descripcion"), fuente("fuente"), codigo("texto"), casilla("para_todos"));
            case FORMULARIO -> List.of(texto("nombre"), parrafo("descripcion"), codigo("pagina"), opcion("lenguaje", CODIGO), codigo("texto"),
                    casilla("para_todos"));
            case ANALISIS -> List.of(texto("nombre"), parrafo("descripcion"), enlace("cubo", CUBO), codigo("texto"), casilla("para_todos"));
            case SERVIDOR_ARCHIVOS -> List.of(texto("nombre"), parrafo("descripcion"), opcion("tipo", nombres(Conector.Tipo.values())), texto("servidor"),
                    decimal("puerto").opcional(), texto("usuario").opcional(), clave("clave"), texto("huella").opcional());
            case TRANSFERENCIA -> List.of(texto("nombre"), parrafo("descripcion"), enlace("servidor_archivos", SERVIDOR_ARCHIVOS),
                    opcion("sentido", nombres(Transferencias.Sentido.values())), parrafo("nombres"), enlace("programa_nombres", PROGRAMA).opcional(),
                    texto("carpeta").opcional(), texto("carpeta_local").opcional(), enlace("programa", PROGRAMA).opcional(),
                    casilla("leer"), texto("codificacion").opcional(), decimal("saltar").opcional(),
                    opcion("corte", Stream.concat(Stream.of(""), Stream.of(Transferencias.Corte.values()).map(Enum::name)).toList()).opcional(),
                    texto("separador").opcional(), parrafo("partes"));
            case KPI -> List.of(enlace("objetivo_estrategico", OBJETIVO), texto("nombre"), parrafo("descripcion"),
                    texto("unidad").opcional(), enlace("formula", FORMULA), enlace("tendencia", TENDENCIA).opcional(),
                    opcion("agregacion", nombres(Agregacion.values())), enlace("agregacion_propia", AGREGACION).opcional(),
                    decimal("maximo"), decimal("objetivo"), decimal("minimo"),
                    opcion("criterio", nombres(Valoracion.Criterio.values())),
                    opcion("comparar_con", List.of("OBJETIVO", "MINIMO")), decimal("margen"),
                    enlaces("departamento", DEPARTAMENTO), casilla("por_departamento"),
                    enlaces("empleado", EMPLEADO), casilla("por_empleado"), casilla("activo"));
            case PRONOSTICO -> List.of(texto("nombre"), parrafo("descripcion"), decimal("coeficiente_1"), decimal("coeficiente_2"), decimal("coeficiente_3"),
                    opcion("diferencias", List.of("1", "2", "3", "4", "5")), opcion("periodos", List.of("1", "2", "3", "4", "5", "6")),
                    opcion("frecuencia", nombres(Frecuencia.values())), fecha("desde"), fecha("hasta"),
                    enlace("departamento", DEPARTAMENTO).opcional(), enlace("empleado", EMPLEADO).opcional());
        };
    }

    /** Las que solo puede ver y cambiar quien administra, porque lo que hacen tiene acceso a todos los datos. */
    boolean administrada() {
        return this == PROGRAMA || this == SERVIDOR_ARCHIVOS || this == TRANSFERENCIA || disenada();
    }

    /** Las que se pueden ofrecer a todas las cuentas con {@link Disenos}. */
    boolean disenada() {
        return switch (this) {
            case PLANTILLA, FORMULARIO, CUBO, ANALISIS -> true;
            default -> false;
        };
    }

    String tabla() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Columna que indica a qué elemento pertenece, en las fichas que tienen peso; null en las demás. */
    String padre() {
        return switch (this) {
            case PERSPECTIVA -> "vision";
            case OBJETIVO -> "perspectiva";
            case KPI -> "objetivo_estrategico";
            default -> null;
        };
    }

    private static List<String> nombres(Enum<?>[] valores) {
        return Stream.of(valores).map(Enum::name).toList();
    }
}
