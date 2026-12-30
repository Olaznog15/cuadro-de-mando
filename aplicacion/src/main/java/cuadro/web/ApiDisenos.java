package cuadro.web;

import cuadro.cuadromando.Disenos;
import cuadro.cuadromando.Ficha;
import cuadro.datos.Registro;
import cuadro.seguridad.Permiso;
import cuadro.util.Json;
import java.util.HashMap;
import java.util.Map;

/** Parte de la API de los informes propios, los formularios y los cubos. */
final class ApiDisenos {
    private static final int MDX_MAXIMO = 20_000;
    private static final int ACCION_MAXIMA = 100;

    private final Disenos disenos;
    private final Registro registro;

    ApiDisenos(Disenos disenos, Registro registro) {
        this.disenos = disenos;
        this.registro = registro;
    }

    Map<String, Ruta> rutas() {
        return Map.of(
                "GET /disenos", new Ruta(Permiso.VER, p -> Map.of("disenos", de(p).listar(p.datos().opcion("tipo", Ficha.class)))),
                "GET /plantillas/parametros", new Ruta(Permiso.VER, p -> Map.of("parametros", de(p).parametros(id(p)))),
                "GET /plantillas/pdf", new Ruta(Permiso.VER, this::pdf),
                "POST /formularios/hacer", new Ruta(Permiso.VER, this::formulario),
                "GET /cubos/estructura", new Ruta(Permiso.VER, p -> Map.of("cubos", de(p).estructura(id(p)))),
                "GET /analisis", new Ruta(Permiso.VER, p -> Map.of("mdx", de(p).mdx(id(p)))),
                "POST /cubos/analizar", new Ruta(Permiso.VER, p -> de(p).analizar(id(p), p.datos().textoLibre("mdx", MDX_MAXIMO), p.datos().textoLibre("idioma", 5))));
    }

    /** Los parámetros del informe van en la dirección con su nombre, como en bamboobsc, para poder enlazarlo ya relleno. */
    private Object pdf(Peticion p) {
        Map<String, Object> valores = new HashMap<>(p.datos().valores());
        valores.remove("id");
        var pdf = de(p).pdf(id(p), valores);
        return new Archivo(pdf.nombre(), pdf.bytes());
    }

    private Object formulario(Peticion p) {
        Datos d = p.datos();
        String accion = d.textoLibre("accion", ACCION_MAXIMA);
        var datos = d.dentro("datos").valores();
        if (!accion.isEmpty()) registro.anotar(p.usuario().cuenta(), "FORMULARIO", id(p) + " " + accion + " " + Json.escribir(datos));
        return de(p).formulario(id(p), accion, datos);
    }

    private Disenos de(Peticion p) {
        return p.usuario().permisos().contains(Permiso.ADMINISTRAR) ? disenos.conTodos() : disenos;
    }

    private static long id(Peticion p) {
        return p.datos().id("id");
    }
}
