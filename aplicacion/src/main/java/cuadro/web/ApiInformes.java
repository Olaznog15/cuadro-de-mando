package cuadro.web;

import cuadro.calculo.Frecuencia;
import cuadro.calculo.Puntuacion;
import cuadro.cuadromando.Adjuntos;
import cuadro.cuadromando.Ajustes;
import cuadro.cuadromando.Ajustes.Ajuste;
import cuadro.cuadromando.Ajustes.Tramo;
import cuadro.cuadromando.CuadroMando;
import cuadro.cuadromando.Estrategia;
import cuadro.cuadromando.Ficha;
import cuadro.cuadromando.Filtro;
import cuadro.cuadromando.Historico;
import cuadro.cuadromando.Informe;
import cuadro.cuadromando.Pronosticos;
import cuadro.cuadromando.Tendencias;
import cuadro.datos.Base;
import cuadro.datos.Registro;
import cuadro.seguridad.Permiso;
import cuadro.seguridad.Usuarios;
import cuadro.util.ErrorUso;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Parte de la API que consulta resultados: informe, tendencias, histórico, estrategia, adjuntos y ajustes. */
final class ApiInformes {
    private static final int NOMBRE_MAXIMO = 200;
    private static final int DAFO_MAXIMO = 2_000;
    private static final int AJUSTE_MAXIMO = 10_000;
    private static final int LADO_MAPA = 10_000;

    private final Usuarios usuarios;
    private final Registro registro;
    private final CuadroMando cuadro;
    private final Tendencias tendencias;
    private final Pronosticos pronosticos;
    private final Historico historico;
    private final Estrategia estrategia;
    private final Base base;
    private final Ajustes ajustes;

    ApiInformes(Base base, Usuarios usuarios, CuadroMando cuadro, Historico historico, Registro registro) {
        this.usuarios = usuarios;
        this.registro = registro;
        this.cuadro = cuadro;
        this.tendencias = new Tendencias(base, cuadro);
        this.pronosticos = new Pronosticos(base, cuadro);
        this.historico = historico;
        this.estrategia = new Estrategia(base);
        this.base = base;
        this.ajustes = new Ajustes(base);
    }

    Object informe(Peticion p) {
        Informe informe = cuadro.informe(p.datos().id("vision"), filtro(p, p.datos()));
        return Map.of("columnas", informe.columnas(), "vision", nodo(informe.vision()));
    }

    Object tendencias(Peticion p) {
        Datos d = p.datos();
        var c = tendencias.comparar(d.id("vision"), filtro(p, d.dentro("actual")), filtro(p, d.dentro("anterior")));
        return Map.of("columnas", c.columnas(), "lineas", c.lineas().stream().map(l -> Map.of("nombre", l.nombre(),
                "actual", valor(l.actual()), "anterior", valor(l.anterior()), "cambio", valor(l.cambio()),
                "columnas", l.columnas().stream().map(ApiInformes::valor).toList())).toList());
    }

    Object pronostico(Peticion p) {
        return pronosticos.calcular(p.datos().id("pronostico"), p.datos().id("vision"), filtro(p, p.datos()));
    }

    Object historico(Peticion p) {
        Datos d = p.datos();
        Long departamento = d.idOpcional("departamento");
        Long empleado = d.idOpcional("empleado");
        usuarios.vista(p.usuario()).comprobar(departamento, empleado);
        LocalDate hasta = d.fecha("hasta");
        return Map.of("dias", hasta.minusDays(Historico.DIAS - 1L).datesUntil(hasta.plusDays(1)).toList(),
                "series", historico.leer(d.id("vision"), d.opcion("nivel", Historico.Nivel.class), d.opcion("frecuencia", Frecuencia.class),
                        departamento, empleado, hasta).stream().map(s -> Map.of("nombre", s.nombre(), "valores", s.valores())).toList());
    }

    Object dafo(Peticion p) {
        Long departamento = p.datos().idOpcional("departamento");
        usuarios.vista(p.usuario()).comprobar(departamento, null);
        var dafo = estrategia.dafo(p.datos().id("vision"), departamento);
        return Map.of("perspectivas", Api.lista(dafo.perspectivas()), "celdas", dafo.celdas().stream()
                .map(c -> Map.of("perspectiva", c.perspectiva(), "tipo", c.tipo(), "texto", c.texto())).toList());
    }

    Object guardarDafo(Peticion p) {
        Datos d = p.datos();
        usuarios.vista(p.usuario()).comprobar(d.idOpcional("departamento"), null);
        var celdas = d.grupos("celdas").stream().map(c -> new Estrategia.Celda(c.id("perspectiva"),
                c.opcion("tipo", Estrategia.Tipo.class), c.textoLibre("texto", DAFO_MAXIMO))).toList();
        return cambiar(p, "EDITAR_DAFO", String.valueOf(d.id("vision")), () -> estrategia.guardarDafo(d.id("vision"), d.idOpcional("departamento"), celdas));
    }

    Object mapa(Peticion p) {
        var mapa = estrategia.mapa(p.datos().id("vision"));
        return Map.of("objetivos", mapa.objetivos().stream().map(o -> {
            Map<String, Object> json = new LinkedHashMap<>();
            json.put("id", o.id());
            json.put("nombre", o.nombre());
            json.put("perspectiva", o.perspectiva());
            json.put("x", o.x());
            json.put("y", o.y());
            return json;
        }).toList(), "flechas", mapa.flechas().stream().map(f -> Map.of("origen", f.origen(), "destino", f.destino())).toList());
    }

    Object guardarMapa(Peticion p) {
        Datos d = p.datos();
        var posiciones = d.grupos("posiciones").stream().map(x -> new Estrategia.Posicion(x.id("objetivo"), coordenada(x, "x"), coordenada(x, "y"))).toList();
        var flechas = d.grupos("flechas").stream().map(x -> new Estrategia.Flecha(x.id("origen"), x.id("destino"))).toList();
        return cambiar(p, "EDITAR_MAPA", String.valueOf(d.id("vision")), () -> estrategia.guardarMapa(d.id("vision"), posiciones, flechas));
    }

    Object listarAdjuntos(Peticion p) {
        return Map.of("adjuntos", adjuntos(p).listar());
    }

    Object leerAdjunto(Peticion p) {
        var a = adjuntos(p).leer(p.datos().id("id"));
        return new Archivo(a.nombre(), a.bytes());
    }

    /** El cuerpo de la petición es el archivo; la ficha y el nombre van en la dirección. */
    Object guardarAdjunto(Peticion p) {
        Datos d = p.datos();
        d.texto("nombre");
        byte[] contenido = p.archivo();
        String nombre = d.textoLibre("nombre", NOMBRE_MAXIMO);
        return cambiar(p, "ADJUNTAR", d.id("ficha") + " " + nombre, () -> adjuntos(p).guardar(d.id("ficha"), nombre, contenido));
    }

    Object borrarAdjunto(Peticion p) {
        return cambiar(p, "ELIMINAR_ADJUNTO", String.valueOf(p.datos().id("id")), () -> adjuntos(p).borrar(p.datos().id("id")));
    }

    /** Los de los KPI o, si se pide, los de los informes propios, que solo ve quien administra. */
    private Adjuntos adjuntos(Peticion p) {
        if (!p.datos().valores().containsKey("tipo")) return new Adjuntos(base, Ficha.KPI);
        if (!p.usuario().permisos().contains(Permiso.ADMINISTRAR)) throw new ErrorUso("Solo quien administra puede escribir código");
        return new Adjuntos(base, Ficha.PLANTILLA);
    }

    Object ajustes(Peticion p) {
        return Map.of("ajustes", ajustes.leer(), "colores", ajustes.colores().stream()
                .map(t -> Map.of("desde", t.desde(), "texto", t.texto(), "fondo", t.fondo())).toList());
    }

    Object guardarAjustes(Peticion p) {
        Map<Ajuste, String> valores = new EnumMap<>(Ajuste.class);
        for (Ajuste a : Ajuste.values()) if (p.datos().valores().containsKey(a.name())) valores.put(a, p.datos().textoLibre(a.name(), AJUSTE_MAXIMO));
        return cambiar(p, "EDITAR_AJUSTES", "", () -> ajustes.guardar(valores));
    }

    Object guardarColores(Peticion p) {
        List<Tramo> tramos = p.datos().grupos("colores").stream()
                .map(c -> new Tramo(entero(c, "desde", 1_000_000_000), c.texto("texto"), c.texto("fondo"))).toList();
        return cambiar(p, "EDITAR_COLORES", "", () -> ajustes.guardarColores(tramos));
    }

    private Object cambiar(Peticion p, String accion, String detalle, Runnable cambio) {
        registro.cambiar(p.usuario().cuenta(), accion, detalle, cambio);
        return Map.of();
    }

    /** Lee el filtro y comprueba que la cuenta puede consultar esos datos. */
    private Filtro filtro(Peticion p, Datos d) {
        Filtro f = new Filtro(d.opcion("frecuencia", Frecuencia.class), d.fecha("desde"), d.fecha("hasta"),
                d.idOpcional("departamento"), d.idOpcional("empleado"));
        usuarios.vista(p.usuario()).comprobar(f.departamento(), f.empleado());
        return f;
    }

    private static int coordenada(Datos d, String nombre) {
        return Math.max(0, entero(d, nombre, LADO_MAPA));
    }

    private static int entero(Datos d, String nombre, int limite) {
        BigDecimal n = d.numero(nombre).setScale(0, RoundingMode.HALF_UP);
        if (n.abs().compareTo(BigDecimal.valueOf(limite)) > 0) throw new ErrorUso("Número no válido en «" + nombre + "»");
        return n.intValue();
    }

    static Map<String, Object> nodo(Informe.Nodo n) {
        Map<String, Object> json = resultado(n.puntuacion(), n.color());
        json.put("id", n.id());
        json.put("nombre", n.nombre());
        json.put("peso", n.peso());
        json.put("objetivo", n.objetivo());
        json.put("unidad", n.unidad());
        json.put("valoracion", n.valoracion());
        json.put("descripcion", n.detalle().descripcion());
        json.put("maximo", n.detalle().maximo());
        json.put("minimo", n.detalle().minimo());
        json.put("formula", n.detalle().formula());
        json.put("agregacion", n.detalle().agregacion());
        json.put("criterio", n.detalle().criterio());
        json.put("periodos", n.periodos().values().stream().map(x -> resultado(x.puntuacion(), x.color())).toList());
        json.put("hijos", n.hijos().stream().map(ApiInformes::nodo).toList());
        return json;
    }

    private static Map<String, Object> resultado(Puntuacion p, Informe.Color color) {
        Map<String, Object> json = valor(p);
        json.put("texto", color.texto());
        json.put("fondo", color.fondo());
        return json;
    }

    private static Map<String, Object> valor(Puntuacion p) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("estado", p.estado());
        json.put("valor", p.tieneValor() ? p.valor().setScale(2, RoundingMode.HALF_UP) : null);
        json.put("cobertura", p.cobertura().setScale(0, RoundingMode.FLOOR));
        json.put("avisos", p.avisos());
        return json;
    }
}
