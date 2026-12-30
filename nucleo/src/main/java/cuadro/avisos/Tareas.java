package cuadro.avisos;

import cuadro.archivos.Transferencias;
import cuadro.calculo.Frecuencia;
import cuadro.cuadromando.Ajustes;
import cuadro.cuadromando.Ajustes.Ajuste;
import cuadro.cuadromando.Ajustes.Tramo;
import cuadro.cuadromando.Historico;
import cuadro.cuadromando.Historico.Nivel;
import cuadro.cuadromando.Historico.Punto;
import cuadro.datos.Base;
import cuadro.programas.Interprete;
import cuadro.programas.Interprete.Acceso;
import cuadro.programas.Lenguaje;
import cuadro.util.ErrorUso;
import cuadro.util.Textos;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.DecimalFormatSymbols;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Trabajos que la aplicación hace sola a una hora.
 *
 * <p>Si a la hora prevista estaba cerrada, los hace una vez al abrirse.
 */
public final class Tareas {
    public enum Tipo { HISTORICO, AVISO_PUNTUACIONES, PROGRAMA, TRANSFERENCIA, COPIA }

    public enum Avisar { NUNCA, FALLO, EXITO, SIEMPRE }

    /** Cuándo se hace. Lo que es null vale para todos: todos los días, todas las horas o todos los minutos. El día 1 es el lunes. */
    public record Cuando(Integer dia, Integer hora, Integer minuto) {
        boolean toca(LocalDateTime m) {
            return (dia == null || dia == m.getDayOfWeek().getValue()) && (hora == null || hora == m.getHour()) && (minuto == null || minuto == m.getMinute());
        }

        /** La última vez que tocaba hacerlo, hasta el minuto indicado incluido. */
        LocalDateTime anterior(LocalDateTime ahora) {
            return Stream.iterate(ahora.truncatedTo(ChronoUnit.MINUTES), m -> m.minusMinutes(1)).filter(this::toca).findFirst().orElseThrow();
        }
    }

    /** Qué puntuaciones se avisan. Lo que es null no limita. */
    public record Aviso(String para, Frecuencia frecuencia, Long departamento, Long empleado, Long vision, Nivel nivel, BigDecimal minimo, BigDecimal maximo) {}

    /** @param id null si es nueva @param programa solo en PROGRAMA @param transferencia solo en TRANSFERENCIA; lo que cuenten las dos se envía a «aviso.para» @param avisar cuándo se escribe al contacto para decirle cómo ha ido */
    public record Tarea(Long id, String nombre, Tipo tipo, boolean activa, Cuando cuando, Avisar avisar, String contacto, Aviso aviso, Long programa, Long transferencia, LocalDateTime ultima) {}

    /** @param error vacío si ha ido bien */
    public record Ejecucion(long tarea, long inicio, long fin, String error) {}

    private static final String COLUMNAS = """
            nombre, tipo, activa, dia, hora, minuto, avisar, contacto, para, frecuencia, departamento, empleado, vision, nivel, minimo, maximo, programa, transferencia, ultima, id""";
    private static final Duration CONSERVAR = Duration.ofDays(90);

    private final Base base;
    private final Historico historico;
    private final Ajustes ajustes;
    private final Correo correo;
    private final Interprete interprete;
    private final Transferencias transferencias;
    private final Runnable copiar;
    private final Clock reloj;
    private final Supplier<Textos> textos;

    /** @param copiar hace una copia de seguridad @param reloj con la zona horaria de este equipo @param textos los del idioma de los correos */
    public Tareas(Base base, Historico historico, Ajustes ajustes, Correo correo, Interprete interprete, Transferencias transferencias, Runnable copiar, Clock reloj, Supplier<Textos> textos) {
        this.base = base;
        this.historico = historico;
        this.ajustes = ajustes;
        this.correo = correo;
        this.interprete = interprete;
        this.transferencias = transferencias;
        this.copiar = copiar;
        this.reloj = reloj;
        this.textos = textos;
    }

    public List<Tarea> listar() {
        return base.consultar("SELECT " + COLUMNAS + " FROM tarea ORDER BY id", Tareas::leer);
    }

    /** Una tarea nueva espera a su hora; no se hace por las veces que ya han pasado. */
    public void guardar(Tarea t) {
        if (t.nombre().isBlank()) throw new ErrorUso("Falta el nombre");
        List<String> contactos = Correo.direcciones(t.contacto());
        if (t.avisar() != Avisar.NUNCA && contactos.isEmpty()) throw new ErrorUso("Indica a quién se avisa de cómo ha ido");
        Aviso a = t.aviso();
        if (t.tipo() == Tipo.AVISO_PUNTUACIONES && Correo.direcciones(a.para()).isEmpty()) throw new ErrorUso("Indica quién recibe las puntuaciones");
        if (t.tipo() == Tipo.PROGRAMA && t.programa() == null) throw new ErrorUso("Elige el programa");
        if (t.tipo() == Tipo.TRANSFERENCIA && t.transferencia() == null) throw new ErrorUso("Elige la transferencia");
        if (t.tipo() == Tipo.PROGRAMA || t.tipo() == Tipo.TRANSFERENCIA) Correo.direcciones(a.para()); // avisa si alguna está mal
        if (a.departamento() != null && a.empleado() != null) throw new ErrorUso("Elige un departamento o un empleado, no los dos");
        base.transaccion(() -> {
            if (!base.consultar("SELECT 1 FROM tarea WHERE nombre = ? AND id IS NOT ?", _ -> true, t.nombre(), t.id()).isEmpty())
                throw new ErrorUso("Ya existe una tarea con ese nombre");
            Object[] valores = {t.nombre(), t.tipo(), t.activa() ? 1 : 0, t.cuando().dia(), t.cuando().hora(), t.cuando().minuto(), t.avisar(), t.contacto(),
                a.para(), a.frecuencia(), a.departamento(), a.empleado(), a.vision(), a.nivel(), a.minimo(), a.maximo(), t.programa(), t.transferencia(), ahora(), t.id()};
            if (t.id() == null) base.ejecutar("INSERT INTO tarea (" + COLUMNAS + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", valores);
            else if (base.ejecutar("UPDATE tarea SET " + COLUMNAS.replace(", id", "").replace(",", " = ?,") + " = ? WHERE id = ?", valores) == 0) throw noExiste();
            return null;
        });
    }

    public void borrar(long id) {
        if (base.ejecutar("DELETE FROM tarea WHERE id = ?", id) == 0) throw noExiste();
    }

    /** Las últimas veces, de la más reciente a la más antigua. */
    public List<Ejecucion> ejecuciones(long tarea) {
        return base.consultar("SELECT tarea, inicio, fin, error FROM tarea_ejecucion WHERE tarea = ? ORDER BY id DESC LIMIT 50",
                r -> new Ejecucion(r.getLong(1), r.getLong(2), r.getLong(3), r.getString(4)), tarea);
    }

    /** Hace las tareas que tocan. Hay que llamarlo cada minuto. */
    public void hacerPendientes() {
        LocalDateTime ahora = ahora();
        for (Tarea t : listar()) {
            if (t.activa() && (t.ultima() == null || t.cuando().anterior(ahora).isAfter(t.ultima()))) hacer(t);
        }
        base.ejecutar("DELETE FROM tarea_ejecucion WHERE inicio < ?", reloj.instant().minus(CONSERVAR).getEpochSecond());
    }

    /** Hace ahora una tarea, aunque no toque o esté desactivada. */
    public Ejecucion hacer(long id) {
        return hacer(listar().stream().filter(t -> t.id() == id).findFirst().orElseThrow(Tareas::noExiste));
    }

    private synchronized Ejecucion hacer(Tarea t) {
        long inicio = reloj.instant().getEpochSecond();
        base.ejecutar("UPDATE tarea SET ultima = ? WHERE id = ?", ahora(), t.id());
        String error = "";
        try {
            switch (t.tipo()) {
                case HISTORICO -> historico.guardar(ahora().toLocalDate(), ajustes.diasHistorico());
                case AVISO_PUNTUACIONES -> avisarPuntuaciones(t.aviso());
                case PROGRAMA -> hacerPrograma(t);
                case COPIA -> copiar.run();
                case TRANSFERENCIA -> enviarResultado(t, transferencias.hacer(t.transferencia()), "");
            }
        } catch (RuntimeException e) {
            error = e.getMessage() == null ? e.toString() : e.getMessage();
        }
        long fin = reloj.instant().getEpochSecond();
        base.ejecutar("INSERT INTO tarea_ejecucion (tarea, inicio, fin, error) VALUES (?, ?, ?, ?)", t.id(), inicio, fin, error);
        if (t.avisar() == Avisar.SIEMPRE || t.avisar() == (error.isEmpty() ? Avisar.EXITO : Avisar.FALLO))
            correo.encolar(t.contacto(), textos.get().traducir(error.isEmpty() ? "Tarea hecha" : "Ha fallado la tarea") + ": " + t.nombre(),
                    "<p>" + ahora().toString().replace('T', ' ') + "</p><p>" + Html.texto(textos.get().traducir(error)) + "</p>");
        return new Ejecucion(t.id(), inicio, fin, error);
    }

    private void hacerPrograma(Tarea t) {
        var r = base.consultar("SELECT lenguaje, texto FROM programa WHERE id = ?", x -> List.of(x.getString(1), x.getString(2)), t.programa()).getFirst();
        var hecho = interprete.ejecutar(Lenguaje.valueOf(r.getFirst()), r.getLast(), Map.of(), Acceso.COMPLETO);
        enviarResultado(t, hecho.salida(), hecho.valor() instanceof String s ? s : "");
    }

    /** @param valor si es HTML, se envía tal cual y sin la salida */
    private void enviarResultado(Tarea t, String salida, String valor) {
        String texto = salida + valor;
        if (!texto.isBlank() && !t.aviso().para().isBlank())
            correo.encolar(t.aviso().para(), t.nombre(), valor.stripLeading().startsWith("<") ? valor : "<pre>" + Html.texto(texto) + "</pre>");
    }

    /** Envía las puntuaciones del último día guardado antes de hoy, que ya no van a cambiar. */
    private void avisarPuntuaciones(Aviso a) {
        if (!correo.activo()) throw new ErrorUso("El correo no está configurado o está desactivado");
        List<Punto> puntos = historico.ultimoDia(ahora().toLocalDate(), a.frecuencia(), a.departamento(), a.empleado()).stream()
                .filter(p -> (a.vision() == null || a.vision() == p.vision()) && (a.nivel() == null || a.nivel() == p.nivel())
                        && (a.minimo() == null || p.valor().compareTo(a.minimo()) >= 0) && (a.maximo() == null || p.valor().compareTo(a.maximo()) <= 0)).toList();
        if (puntos.isEmpty()) return;
        LocalDate fecha = puntos.getFirst().fecha();
        List<Tramo> colores = ajustes.colores();
        Textos t = textos.get();
        String titulo = t.traducir("Puntuaciones del " + fecha);
        String coma = String.valueOf(DecimalFormatSymbols.getInstance(Locale.of(ajustes.leer().get(Ajuste.IDIOMA))).getDecimalSeparator());
        correo.encolar(a.para(), titulo, "<h2>" + titulo + "</h2><table cellpadding=\"6\" style=\"border-collapse:collapse\">"
                + puntos.stream().map(p -> {
                    Tramo c = colores.stream().filter(x -> p.valor().compareTo(BigDecimal.valueOf(x.desde())) >= 0).reduce((_, x) -> x).orElse(colores.getFirst());
                    return "<tr><td>" + Html.texto(t.traducir("TITULO_" + p.nivel())) + "</td><td>" + Html.texto(p.nombre()) + "</td><td align=\"right\" style=\"color:%s;background:%s\">%s</td></tr>"
                            .formatted(c.texto(), c.fondo(), p.valor().toPlainString().replace(".", coma));
                }).collect(Collectors.joining()) + "</table>");
    }

    private LocalDateTime ahora() {
        return LocalDateTime.now(reloj).truncatedTo(ChronoUnit.MINUTES);
    }

    private static Tarea leer(ResultSet r) throws SQLException {
        return new Tarea(r.getLong(20), r.getString(1), Tipo.valueOf(r.getString(2)), r.getBoolean(3),
                new Cuando((Integer) r.getObject(4), (Integer) r.getObject(5), (Integer) r.getObject(6)), Avisar.valueOf(r.getString(7)), r.getString(8),
                new Aviso(r.getString(9), Frecuencia.valueOf(r.getString(10)), id(r, 11), id(r, 12), id(r, 13),
                        r.getString(14) == null ? null : Nivel.valueOf(r.getString(14)), decimal(r, 15), decimal(r, 16)),
                id(r, 17), id(r, 18), r.getString(19) == null ? null : LocalDateTime.parse(r.getString(19)));
    }

    private static Long id(ResultSet r, int columna) throws SQLException {
        return r.getString(columna) == null ? null : r.getLong(columna);
    }

    private static BigDecimal decimal(ResultSet r, int columna) throws SQLException {
        return r.getString(columna) == null ? null : new BigDecimal(r.getString(columna));
    }

    private static ErrorUso noExiste() {
        return new ErrorUso("Esa tarea ya no existe");
    }
}
