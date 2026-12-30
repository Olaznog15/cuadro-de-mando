package cuadro.archivos;

import cuadro.archivos.Conector.Conexion;
import cuadro.archivos.Conector.Servidor;
import cuadro.archivos.Conector.Tipo;
import cuadro.calculo.ErrorFormula;
import cuadro.datos.Base;
import cuadro.programas.Interprete;
import cuadro.programas.Interprete.Acceso;
import cuadro.programas.Interprete.Resultado;
import cuadro.programas.Lenguaje;
import cuadro.util.ErrorUso;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Trae archivos de otros servidores o los lleva a ellos. Un programa puede preparar lo que sale o usar lo que llega. */
public final class Transferencias {
    public enum Sentido { BAJAR, SUBIR }

    /** Cómo se separan los datos de cada línea de un archivo de texto. */
    public enum Corte { SEPARADOR, POSICIONES, BYTES }

    /** @param desde desde 1; con SEPARADOR, el número de la columna @param hasta incluido; con SEPARADOR no se usa */
    record Parte(String nombre, int desde, int hasta) {}

    private record Transferencia(long servidor, Sentido sentido, String carpeta, Path local, String nombres, Long programaNombres, Long programa,
            boolean leer, String codificacion, int saltar, String corte, String separador, String partes) {}

    private static final Pattern FECHA = Pattern.compile("\\{fecha([+-]\\d{1,4})?(?::([^}]+))?}");
    private static final Pattern NOMBRE_PELIGROSO = Pattern.compile("[\\\\/:*?\"<>|\\p{Cntrl}]|^\\.{1,2}$|^$");
    private static final int LECTURA_MAXIMA = 20 * 1024 * 1024;

    private final Base base;
    private final Conector conector;
    private final Interprete interprete;
    private final Path carpeta;
    private final Clock reloj;

    /** @param carpeta donde se dejan los archivos si la transferencia no dice otra */
    public Transferencias(Base base, Conector conector, Interprete interprete, Path carpeta, Clock reloj) {
        this.base = base;
        this.conector = conector;
        this.interprete = interprete;
        this.carpeta = carpeta;
        this.reloj = reloj;
    }

    /** Reglas para guardar una transferencia. */
    public static void comprobar(Map<String, Object> v) {
        if (textoDe(v, "nombres").isBlank() && v.get("programa_nombres") == null) throw new ErrorUso("Escribe los nombres de los archivos o elige un programa que los diga");
        cambiarFechas(textoDe(v, "nombres"), LocalDateTime.MIN.withYear(2000));
        juego(textoDe(v, "codificacion"));
        if (!textoDe(v, "carpeta_local").isBlank() && !ruta(textoDe(v, "carpeta_local")).isAbsolute()) throw new ErrorUso("La carpeta de este equipo tiene que ser una ruta completa");
        if (textoDe(v, "corte").isEmpty()) return;
        partes(textoDe(v, "partes"), Corte.valueOf(textoDe(v, "corte")));
        if (textoDe(v, "corte").equals(Corte.SEPARADOR.name()) && textoDe(v, "separador").isEmpty()) throw new ErrorUso("Falta el separador");
    }

    /** Se conecta y mira la carpeta inicial. La primera vez apunta la huella del servidor. */
    public List<String> probar(long servidor) {
        try (Conexion c = abrir(servidor, "")) {
            return c.nombres();
        } catch (Exception e) {
            throw fallo(e);
        }
    }

    /** @return qué archivos se han movido y lo que haya escrito el programa */
    public String hacer(long id) {
        Transferencia t = leer(id);
        try {
            Files.createDirectories(t.local());
            String salida = "";
            if (t.sentido() == Sentido.SUBIR && t.programa() != null) salida = programa(t.programa(), Map.of("carpeta", t.local().toString())).salida();
            List<String> nombres = nombres(t);
            List<Path> archivos;
            try (Conexion c = abrir(t.servidor(), t.carpeta())) {
                archivos = t.sentido() == Sentido.BAJAR ? bajar(c, nombres, t.local()) : subir(c, nombres, t.local());
            }
            if (t.sentido() == Sentido.BAJAR && t.programa() != null) {
                List<Map<String, Object>> contenido = new ArrayList<>();
                for (Path a : archivos) contenido.add(contenido(a, t));
                salida = programa(t.programa(), Map.of("carpeta", t.local().toString(), "archivos", contenido)).salida();
            }
            return archivos.stream().map(a -> a.getFileName() + "\n").collect(Collectors.joining()) + salida;
        } catch (Exception e) {
            throw fallo(e);
        }
    }

    private static List<Path> bajar(Conexion c, List<String> nombres, Path local) throws Exception {
        List<Path> hechos = new ArrayList<>();
        for (String nombre : elegidos(nombres, c.nombres())) {
            // El nombre lo pone el servidor: no puede sacar el archivo de su carpeta.
            if (NOMBRE_PELIGROSO.matcher(nombre).find()) throw new ErrorUso("El nombre «" + nombre + "» no sirve para un archivo de este equipo");
            Path destino = local.resolve(nombre);
            Path parcial = Files.createTempFile(local, "llegando", ".tmp");
            try {
                c.bajar(nombre, parcial);
                Files.move(parcial, destino, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(parcial);
            }
            hechos.add(destino);
        }
        return hechos;
    }

    private static List<Path> subir(Conexion c, List<String> nombres, Path local) throws Exception {
        List<String> hay;
        try (var lista = Files.list(local)) {
            hay = lista.filter(Files::isRegularFile).map(p -> p.getFileName().toString()).sorted().toList();
        }
        List<Path> hechos = new ArrayList<>();
        for (String nombre : elegidos(nombres, hay)) {
            Path origen = local.resolve(ruta(nombre)); // un programa puede dar la ruta completa
            if (!Files.isRegularFile(origen)) throw new ErrorUso("No está el archivo " + origen);
            c.subir(origen, origen.getFileName().toString());
            hechos.add(origen);
        }
        return hechos;
    }

    /** Los que tienen * o ? eligen entre los que hay; los demás se piden tal cual. */
    static List<String> elegidos(List<String> pedidos, List<String> hay) {
        return pedidos.stream().flatMap(p -> {
            if (!p.matches(".*[*?].*")) return java.util.stream.Stream.of(p);
            Pattern patron = Pattern.compile(Pattern.quote(p).replace("*", "\\E.*\\Q").replace("?", "\\E.\\Q"));
            return hay.stream().filter(n -> patron.matcher(n).matches());
        }).distinct().toList();
    }

    private List<String> nombres(Transferencia t) {
        List<String> nombres = new ArrayList<>(cambiarFechas(t.nombres(), LocalDateTime.now(reloj)).lines().toList());
        if (t.programaNombres() != null) {
            Object valor = programa(t.programaNombres(), Map.of("carpeta", t.local().toString())).valor();
            if (valor instanceof List<?> lista) lista.forEach(n -> nombres.add(String.valueOf(n)));
            else if (valor != null) nombres.addAll(valor.toString().lines().toList());
        }
        return nombres.stream().map(String::strip).filter(n -> !n.isEmpty()).toList();
    }

    /** {fecha} es hoy como 20260131; {fecha-1:yyyy-MM-dd} es ayer con la forma que se pide. */
    static String cambiarFechas(String texto, LocalDateTime ahora) {
        return FECHA.matcher(texto).replaceAll(m -> {
            try {
                var forma = m.group(2) == null ? DateTimeFormatter.BASIC_ISO_DATE : DateTimeFormatter.ofPattern(m.group(2));
                return Matcher.quoteReplacement(ahora.plusDays(m.group(1) == null ? 0 : Integer.parseInt(m.group(1))).format(forma));
            } catch (RuntimeException e) {
                throw new ErrorUso("Fecha no válida en los nombres: " + m.group());
            }
        });
    }

    private Map<String, Object> contenido(Path archivo, Transferencia t) throws IOException {
        Map<String, Object> datos = new LinkedHashMap<>(Map.of("nombre", archivo.getFileName().toString(), "ruta", archivo.toString()));
        if (!t.leer()) return datos;
        if (Files.size(archivo) > LECTURA_MAXIMA) throw new ErrorUso("El archivo es demasiado grande para leerlo entero: " + archivo.getFileName());
        Charset juego = juego(t.codificacion());
        String texto = new String(Files.readAllBytes(archivo), juego);
        datos.put("texto", texto.startsWith("\uFEFF") ? texto.substring(1) : texto);
        if (!t.corte().isEmpty()) datos.put("filas", filas((String) datos.get("texto"), t.saltar(), Corte.valueOf(t.corte()), t.separador(), partes(t.partes(), Corte.valueOf(t.corte())), juego));
        return datos;
    }

    /** Las líneas vacías no cuentan. */
    static List<Map<String, String>> filas(String texto, int saltar, Corte corte, String separador, List<Parte> partes, Charset juego) {
        List<Map<String, String>> filas = new ArrayList<>();
        int numero = 0;
        for (String linea : texto.lines().toList()) {
            if (++numero <= saltar || linea.isEmpty()) continue;
            byte[] bytes = corte == Corte.BYTES ? linea.getBytes(juego) : null;
            String[] columnas = corte == Corte.SEPARADOR ? linea.split(Pattern.quote(separador.replace("\\t", "\t")), -1) : null;
            int largo = bytes != null ? bytes.length : columnas != null ? columnas.length : linea.length();
            Map<String, String> fila = new LinkedHashMap<>();
            for (Parte p : partes) {
                if (largo < p.hasta()) throw new ErrorUso("A la línea " + numero + " le falta «" + p.nombre() + "»");
                fila.put(p.nombre(), bytes != null ? new String(bytes, p.desde() - 1, p.hasta() - p.desde() + 1, juego)
                        : columnas != null ? columnas[p.desde() - 1] : linea.substring(p.desde() - 1, p.hasta()));
            }
            filas.add(fila);
        }
        return filas;
    }

    /** Una por línea: «nombre;desde;hasta» o, con separador, «nombre;columna». */
    static List<Parte> partes(String texto, Corte corte) {
        List<Parte> partes = new ArrayList<>();
        for (String linea : texto.lines().map(String::strip).filter(l -> !l.isEmpty()).toList()) {
            Matcher m = Pattern.compile(corte == Corte.SEPARADOR ? "([^;]+);\\s*(\\d{1,6})\\s*" : "([^;]+);\\s*(\\d{1,6})\\s*;\\s*(\\d{1,6})\\s*").matcher(linea);
            if (!m.matches()) throw new ErrorUso("No se entiende la parte «" + linea + "»");
            int desde = Integer.parseInt(m.group(2));
            int hasta = corte == Corte.SEPARADOR ? desde : Integer.parseInt(m.group(3));
            if (desde < 1 || hasta < desde) throw new ErrorUso("No se entiende la parte «" + linea + "»");
            partes.add(new Parte(m.group(1).strip(), desde, hasta));
        }
        if (partes.isEmpty()) throw new ErrorUso("Escribe las partes de cada línea");
        return partes;
    }

    private Resultado programa(long id, Map<String, ?> variables) {
        var p = base.consultar("SELECT lenguaje, texto FROM programa WHERE id = ?", r -> List.of(r.getString(1), r.getString(2)), id).getFirst();
        return interprete.ejecutar(Lenguaje.valueOf(p.getFirst()), p.getLast(), variables, Acceso.COMPLETO);
    }

    private Conexion abrir(long id, String carpetaRemota) throws Exception {
        Servidor s = base.consultar("SELECT tipo, servidor, puerto, usuario, clave, huella FROM servidor_archivos WHERE id = ?", r -> {
            Tipo tipo = Tipo.valueOf(r.getString(1));
            return new Servidor(tipo, r.getString(2), r.getString(3) == null ? tipo.puerto : r.getInt(3), r.getString(4), r.getString(5), r.getString(6));
        }, id).stream().findFirst().orElseThrow(() -> new ErrorUso("Ese servidor ya no existe"));
        Conexion c = conector.abrir(s, carpetaRemota);
        if (s.huella().isEmpty() && !c.huella().isEmpty()) base.ejecutar("UPDATE servidor_archivos SET huella = ? WHERE id = ?", c.huella(), id);
        return c;
    }

    private Transferencia leer(long id) {
        return base.consultar("""
                SELECT servidor_archivos, sentido, carpeta, carpeta_local, nombres, programa_nombres, programa, leer, codificacion, saltar, corte, separador, partes
                FROM transferencia WHERE id = ?""", r -> new Transferencia(r.getLong(1), Sentido.valueOf(r.getString(2)), r.getString(3),
                r.getString(4).isEmpty() ? carpeta : ruta(r.getString(4)), r.getString(5), r.getObject(6) == null ? null : r.getLong(6),
                r.getObject(7) == null ? null : r.getLong(7), r.getBoolean(8), r.getString(9), r.getInt(10), r.getString(11), r.getString(12), r.getString(13)), id)
                .stream().findFirst().orElseThrow(() -> new ErrorUso("Esa transferencia ya no existe"));
    }

    private static Charset juego(String nombre) {
        try {
            return nombre.isEmpty() ? StandardCharsets.UTF_8 : Charset.forName(nombre);
        } catch (IllegalArgumentException e) {
            throw new ErrorUso("No existe la codificación " + nombre);
        }
    }

    private static Path ruta(String texto) {
        try {
            return Path.of(texto);
        } catch (InvalidPathException e) {
            throw new ErrorUso("Ruta no válida: " + texto);
        }
    }

    private static String textoDe(Map<String, Object> v, String nombre) {
        return v.get(nombre) instanceof String s ? s : "";
    }

    private static RuntimeException fallo(Exception e) {
        if (e instanceof ErrorUso u) return u;
        if (e instanceof ErrorFormula) return new ErrorUso(e.getMessage());
        String motivo = String.valueOf(e.getMessage() == null ? e : e.getMessage().strip()).replaceFirst("^(java[\\w.]*: )+", "");
        return new ErrorUso("No se ha podido hacer la transferencia. " + motivo);
    }
}
