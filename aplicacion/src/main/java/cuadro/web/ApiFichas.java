package cuadro.web;

import cuadro.consultas.Consultas;
import cuadro.cuadromando.Campo;
import cuadro.cuadromando.Csv;
import cuadro.cuadromando.CuadroMando;
import cuadro.cuadromando.Ficha;
import cuadro.cuadromando.Fichas;
import cuadro.datos.Base;
import cuadro.datos.Registro;
import cuadro.seguridad.Permiso;
import cuadro.seguridad.Usuarios;
import cuadro.seguridad.Usuarios.Usuario;
import cuadro.util.ErrorUso;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Parte de la API que crea y edita fichas: departamentos, empleados, KPI y demás. */
final class ApiFichas {
    private static final String MEDICION = "MEDICION";
    private static final int TEXTO_MAXIMO = 200;
    private static final int PARRAFO_MAXIMO = 10_000;
    private static final int PROGRAMA_MAXIMO = 500_000;
    private static final int CODIGO_MAXIMO = 20;

    private final Base base;
    private final Consultas consultas;
    private final Fichas fichas;
    private final Registro registro;
    private final Usuarios usuarios;
    private final CuadroMando cuadro;

    ApiFichas(Base base, Consultas consultas, Fichas fichas, CuadroMando cuadro, Usuarios usuarios, Registro registro) {
        this.base = base;
        this.consultas = consultas;
        this.fichas = fichas;
        this.registro = registro;
        this.usuarios = usuarios;
        this.cuadro = cuadro;
    }

    /** Además de las filas, devuelve los campos para dibujar el formulario y los nombres a los que enlazan. */
    Object listar(Peticion p) {
        Datos d = p.datos();
        Fichas fichas = fichas(p);
        Ficha ficha = d.opcion("tipo", Ficha.class);
        return base.transaccion(() -> {
            Map<String, Object> enlaces = new LinkedHashMap<>();
            for (Campo c : ficha.campos()) {
                if (c.clase() == Campo.Clase.FUENTE) enlaces.put(c.clase().name(), consultas.fuentes().stream().map(f -> Map.of("id", f.id(), "nombre", f.nombre())).toList());
                if (c.destino() == null) continue;
                enlaces.put(c.destino().name(), fichas.listar(c.destino()).stream()
                        .map(f -> Map.of("id", f.get("id"), "nombre", f.get("nombre"))).toList());
            }
            return Map.of("campos", ficha.campos().stream().map(ApiFichas::campo).toList(),
                    "filas", fichas.listar(ficha), "enlaces", enlaces);
        });
    }

    /** Para elegir uno; editarlos necesita más permiso. */
    Object pronosticos(Peticion p) {
        return Map.of("filas", fichas.listar(Ficha.PRONOSTICO));
    }

    Object guardar(Peticion p) {
        Datos d = p.datos();
        Ficha ficha = d.opcion("tipo", Ficha.class);
        Datos recibidos = d.dentro("valores");
        Map<String, Object> valores = new LinkedHashMap<>();
        for (Campo c : ficha.campos()) valores.put(c.nombre(), valor(c, recibidos));
        return base.transaccion(() -> {
            Long id = d.idOpcional("id");
            long guardada = fichas(p).guardar(ficha, id, recibidos.textoLibre("codigo", CODIGO_MAXIMO), valores);
            registro.anotar(p.usuario().cuenta(), (id == null ? "CREAR_" : "EDITAR_") + ficha, guardada + " " + valores.get("nombre"));
            return Map.of("id", guardada);
        });
    }

    Object borrar(Peticion p) {
        Datos d = p.datos();
        Ficha ficha = d.opcion("tipo", Ficha.class);
        return base.transaccion(() -> {
            fichas(p).borrar(ficha, d.id("id"));
            registro.anotar(p.usuario().cuenta(), "ELIMINAR_" + ficha, String.valueOf(d.id("id")));
            return Map.of();
        });
    }

    Object repartirPesos(Datos d, Usuario usuario) {
        Ficha ficha = d.opcion("tipo", Ficha.class);
        Datos recibidos = d.dentro("pesos");
        Map<Long, BigDecimal> pesos = new LinkedHashMap<>();
        for (String id : recibidos.valores().keySet()) pesos.put(Datos.id("pesos", id), recibidos.numero(id));
        return base.transaccion(() -> {
            fichas.repartirPesos(ficha, d.id("padre"), pesos);
            registro.anotar(usuario.cuenta(), "PESOS_" + ficha, d.id("padre") + " " + pesos);
            return Map.of();
        });
    }

    Object exportar(Peticion p) {
        Datos d = p.datos();
        boolean mediciones = d.texto("tipo").equals(MEDICION);
        String texto = mediciones ? csv(p).exportarMediciones(usuarios.vista(p.usuario())::permite) : csv(p).exportar(d.opcion("tipo", Ficha.class));
        return new Archivo(d.texto("tipo").toLowerCase(Locale.ROOT) + ".csv", texto.getBytes(StandardCharsets.UTF_8));
    }

    /** El cuerpo de la petición es el archivo. */
    Object importar(Peticion p) {
        Datos d = p.datos();
        String texto = texto(p.archivo());
        var r = d.texto("tipo").equals(MEDICION) ? csv(p).importarMediciones(texto, usuarios.vista(p.usuario())::comprobar)
                : csv(p).importar(d.opcion("tipo", Ficha.class), texto);
        if (r.guardadas() > 0) registro.anotar(p.usuario().cuenta(), "IMPORTAR_" + d.texto("tipo"), String.valueOf(r.guardadas()));
        return r;
    }

    private Fichas fichas(Peticion p) {
        return p.usuario().permisos().contains(Permiso.ADMINISTRAR) ? fichas : fichas.sinCodigo();
    }

    private Csv csv(Peticion p) {
        return new Csv(base, fichas(p), cuadro);
    }

    private static String texto(byte[] archivo) {
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(archivo)).toString();
        } catch (CharacterCodingException e) {
            throw new ErrorUso("El archivo no está en UTF-8. En Excel, guárdalo como «CSV UTF-8»");
        }
    }

    private static Object valor(Campo c, Datos d) {
        return switch (c.clase()) {
            case TEXTO -> c.obligatorio() ? noVacio(c, d, TEXTO_MAXIMO) : d.textoLibre(c.nombre(), TEXTO_MAXIMO);
            case CLAVE -> d.valores().get(c.nombre()) instanceof String s && s.length() <= TEXTO_MAXIMO ? s : "";
            case PARRAFO -> d.textoLibre(c.nombre(), PARRAFO_MAXIMO);
            case CODIGO -> noVacio(c, d, PROGRAMA_MAXIMO);
            case FUENTE -> d.idOpcional(c.nombre());
            case DECIMAL -> c.obligatorio() ? d.numero(c.nombre()) : d.numeroOpcional(c.nombre());
            case FECHA -> d.fecha(c.nombre());
            case CASILLA -> d.si(c.nombre());
            case OPCION -> c.obligatorio() ? d.texto(c.nombre()) : d.textoLibre(c.nombre(), TEXTO_MAXIMO);
            case ENLACE -> {
                if (c.obligatorio()) d.id(c.nombre()); // avisa si falta
                yield d.idOpcional(c.nombre());
            }
            case ENLACES -> d.valores().containsKey(c.nombre()) ? d.ids(c.nombre()) : List.of();
        };
    }

    private static String noVacio(Campo c, Datos d, int maximo) {
        d.texto(c.nombre());
        return d.textoLibre(c.nombre(), maximo);
    }

    private static Map<String, Object> campo(Campo c) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("nombre", c.nombre());
        json.put("clase", c.clase());
        json.put("obligatorio", c.obligatorio());
        json.put("opciones", c.opciones());
        json.put("destino", c.destino());
        return json;
    }
}
