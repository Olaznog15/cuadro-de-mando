package cuadro.web;

import cuadro.consultas.Consultas;
import cuadro.consultas.Consultas.Consulta;
import cuadro.consultas.Consultas.Fuente;
import cuadro.consultas.Consultas.Grafico;
import cuadro.consultas.Consultas.Serie;
import cuadro.cuadromando.Espacios;
import cuadro.cuadromando.Espacios.Espacio;
import cuadro.cuadromando.Espacios.Panel;
import cuadro.datos.Registro;
import cuadro.seguridad.Permiso;
import java.util.List;
import java.util.Map;

/** Parte de la API de las consultas SQL y los espacios de trabajo. */
final class ApiConsultas {
    private static final int NOMBRE_MAXIMO = 100;
    private static final int DIRECCION_MAXIMA = 1_000;
    private static final int CODIGO_MAXIMO = 10_000;
    private static final int SQL_MAXIMO = 20_000;

    private final Consultas consultas;
    private final Espacios espacios;
    private final Registro registro;

    ApiConsultas(Consultas consultas, Espacios espacios, Registro registro) {
        this.consultas = consultas;
        this.espacios = espacios;
        this.registro = registro;
    }

    Map<String, Ruta> rutas() {
        return Map.ofEntries(
                Map.entry("GET /consultas", new Ruta(Permiso.VER, this::listar)),
                Map.entry("GET /consultas/hacer", new Ruta(Permiso.VER, p -> consultas.hacer(p.datos().id("id"), administra(p)))),
                Map.entry("POST /consultas/probar", new Ruta(Permiso.ADMINISTRAR, this::probar)),
                Map.entry("POST /consultas", new Ruta(Permiso.ADMINISTRAR, this::guardar)),
                Map.entry("POST /consultas/borrar", new Ruta(Permiso.ADMINISTRAR, p -> cambiar(p, "ELIMINAR_CONSULTA", id(p), () -> consultas.borrar(id(p))))),
                Map.entry("GET /fuentes", new Ruta(Permiso.ADMINISTRAR, _ -> Map.of("fuentes", consultas.fuentes()))),
                Map.entry("GET /fuentes/tablas", new Ruta(Permiso.ADMINISTRAR, p -> Map.of("tablas", consultas.tablas(p.datos().idOpcional("fuente"))))),
                Map.entry("POST /fuentes", new Ruta(Permiso.ADMINISTRAR, this::guardarFuente)),
                Map.entry("POST /fuentes/borrar", new Ruta(Permiso.ADMINISTRAR, p -> cambiar(p, "ELIMINAR_FUENTE", id(p), () -> consultas.borrarFuente(id(p))))),
                Map.entry("GET /espacios", new Ruta(Permiso.VER, _ -> Map.of("espacios", espacios.listar(), "tipos", List.of(Espacios.Tipo.values())))),
                Map.entry("GET /espacios/incrustado", new Ruta(Permiso.VER, p -> new Incrustado(espacios.incrustado(id(p), p.datos().entero("panel"))))),
                Map.entry("POST /espacios", new Ruta(Permiso.ADMINISTRAR, this::guardarEspacio)),
                Map.entry("POST /espacios/borrar", new Ruta(Permiso.ADMINISTRAR, p -> cambiar(p, "ELIMINAR_ESPACIO", id(p), () -> espacios.borrar(id(p))))));
    }

    /** Quien no administra solo recibe el nombre y el dibujo de las que son para todos. */
    private Object listar(Peticion p) {
        boolean todas = administra(p);
        return Map.of("graficos", List.of(Grafico.values()), "consultas", consultas.listar(todas).stream()
                .map(c -> todas ? c : new Consulta(c.id(), c.nombre(), null, "", c.grafico(), true, c.series())).toList());
    }

    private Object probar(Peticion p) {
        String sql = p.datos().textoLibre("sql", SQL_MAXIMO);
        registro.anotar(p.usuario().cuenta(), "PROBAR_CONSULTA", sql);
        return consultas.hacer(p.datos().idOpcional("fuente"), sql);
    }

    private Object guardar(Peticion p) {
        Datos d = p.datos();
        var series = d.grupos("series").stream().map(s -> new Serie(s.textoLibre("etiqueta", NOMBRE_MAXIMO), s.textoLibre("valor", NOMBRE_MAXIMO)))
                .filter(s -> !s.etiqueta().isEmpty() && !s.valor().isEmpty()).toList();
        Consulta c = new Consulta(d.idOpcional("id"), d.textoLibre("nombre", NOMBRE_MAXIMO), d.idOpcional("fuente"), d.textoLibre("sql", SQL_MAXIMO),
                d.opcion("grafico", Grafico.class), d.si("para_todos"), series);
        return cambiar(p, "GUARDAR_CONSULTA", c.nombre() + ": " + c.sql(), () -> consultas.guardar(c));
    }

    private Object guardarFuente(Peticion p) {
        Datos d = p.datos();
        String clave = d.valores().get("clave") instanceof String s ? s : "";
        Fuente f = new Fuente(d.idOpcional("id"), d.textoLibre("nombre", NOMBRE_MAXIMO), d.textoLibre("url", DIRECCION_MAXIMA), d.textoLibre("usuario", NOMBRE_MAXIMO), false);
        return cambiar(p, "GUARDAR_FUENTE", f.nombre(), () -> consultas.guardarFuente(f, clave));
    }

    private Object guardarEspacio(Peticion p) {
        Datos d = p.datos();
        var paneles = d.grupos("paneles").stream().map(x -> new Panel(x.opcion("tipo", Espacios.Tipo.class), x.textoLibre("titulo", NOMBRE_MAXIMO),
                x.si("entero") ? 2 : 1, x.idOpcional("consulta"), x.textoLibre("direccion", CODIGO_MAXIMO))).toList();
        Espacio e = new Espacio(d.idOpcional("id"), d.textoLibre("nombre", NOMBRE_MAXIMO), d.textoLibre("descripcion", DIRECCION_MAXIMA), paneles);
        return cambiar(p, "GUARDAR_ESPACIO", e.nombre(), () -> espacios.guardar(e));
    }

    private static boolean administra(Peticion p) {
        return p.usuario().permisos().contains(Permiso.ADMINISTRAR);
    }

    private static long id(Peticion p) {
        return p.datos().id("id");
    }

    private Object cambiar(Peticion p, String accion, Object detalle, Runnable cambio) {
        registro.cambiar(p.usuario().cuenta(), accion, detalle, cambio);
        return Map.of();
    }
}
