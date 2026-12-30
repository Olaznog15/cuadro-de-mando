package cuadro.avisos;

import cuadro.datos.Base;
import cuadro.util.ErrorUso;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Notas de cada persona y anuncios para las cuentas de la aplicación. */
public final class Agenda {
    /** @param id null si es nueva @param para direcciones que reciben un correo cuando llega la hora; vacío si ninguna */
    public record Nota(Long id, LocalDate fecha, LocalTime desde, LocalTime hasta, String titulo, String texto, String para) {}

    /** @param id null si es nuevo @param usuario null si es para todas las cuentas */
    public record Anuncio(Long id, String titulo, String texto, Long usuario, LocalDate primerDia, LocalDate ultimoDia, LocalTime desde, LocalTime hasta) {}

    private static final String ANUNCIO = "SELECT id, titulo, texto, usuario, primer_dia, ultimo_dia, desde, hasta FROM anuncio ";

    private final Base base;
    private final Correo correo;

    public Agenda(Base base, Correo correo) {
        this.base = base;
        this.correo = correo;
    }

    /** Las notas de un mes. */
    public List<Nota> notas(long usuario, LocalDate mes) {
        LocalDate primero = mes.withDayOfMonth(1);
        return base.consultar("SELECT id, fecha, desde, hasta, titulo, texto, para FROM nota WHERE usuario = ? AND fecha >= ? AND fecha < ? ORDER BY fecha, desde, id",
                r -> new Nota(r.getLong(1), LocalDate.parse(r.getString(2)), LocalTime.parse(r.getString(3)), LocalTime.parse(r.getString(4)),
                        r.getString(5), r.getString(6), r.getString(7)), usuario, primero, primero.plusMonths(1));
    }

    /** Al cambiar una nota, su correo se vuelve a enviar solo si todavía no ha llegado la hora. */
    public void guardarNota(long usuario, Nota n, LocalDateTime ahora) {
        comprobar(n.titulo(), n.desde(), n.hasta());
        Correo.direcciones(n.para());
        int avisada = n.fecha().atTime(n.desde()).isBefore(ahora.truncatedTo(ChronoUnit.MINUTES)) ? 1 : 0;
        Object[] valores = {n.fecha(), n.desde(), n.hasta(), n.titulo(), n.texto(), n.para(), avisada, usuario, n.id()};
        if (n.id() == null) base.ejecutar("INSERT INTO nota (fecha, desde, hasta, titulo, texto, para, avisada, usuario, id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", valores);
        else if (base.ejecutar("UPDATE nota SET fecha = ?, desde = ?, hasta = ?, titulo = ?, texto = ?, para = ?, avisada = ? WHERE usuario = ? AND id = ?", valores) == 0)
            throw new ErrorUso("Esa nota ya no existe");
    }

    public void borrarNota(long usuario, long id) {
        base.ejecutar("DELETE FROM nota WHERE usuario = ? AND id = ?", usuario, id);
    }

    /** Prepara el correo de las notas cuya hora ha llegado. */
    public void avisar(LocalDateTime ahora) {
        base.transaccion(() -> {
            record Aviso(long id, String para, String titulo, String texto, String cuando) {}
            for (Aviso a : base.consultar("SELECT id, para, titulo, texto, fecha || ' ' || desde || ' - ' || hasta FROM nota WHERE avisada = 0 AND para <> '' AND fecha || 'T' || desde <= ?",
                    r -> new Aviso(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5)), ahora.truncatedTo(ChronoUnit.MINUTES))) {
                correo.encolar(a.para(), a.titulo(), "<h2>" + Html.texto(a.titulo()) + "</h2><p>" + Html.texto(a.cuando()) + "</p><p>" + Html.texto(a.texto()) + "</p>");
                base.ejecutar("UPDATE nota SET avisada = 1 WHERE id = ?", a.id());
            }
            return null;
        });
    }

    public List<Anuncio> anuncios() {
        return leer(ANUNCIO + "ORDER BY primer_dia DESC, id DESC");
    }

    /** Los que tiene que ver ahora esa cuenta. */
    public List<Anuncio> vigentes(long usuario, LocalDateTime ahora) {
        return leer(ANUNCIO + "WHERE ifnull(usuario, ?) = ? AND ? BETWEEN primer_dia AND ultimo_dia AND ? BETWEEN desde AND hasta ORDER BY id",
                usuario, usuario, ahora.toLocalDate(), ahora.toLocalTime().truncatedTo(ChronoUnit.MINUTES));
    }

    public void guardarAnuncio(Anuncio a) {
        comprobar(a.titulo(), a.desde(), a.hasta());
        if (a.ultimoDia().isBefore(a.primerDia())) throw new ErrorUso("El último día es anterior al primero");
        Object[] valores = {a.titulo(), a.texto(), a.usuario(), a.primerDia(), a.ultimoDia(), a.desde(), a.hasta(), a.id()};
        if (a.id() == null) base.ejecutar("INSERT INTO anuncio (titulo, texto, usuario, primer_dia, ultimo_dia, desde, hasta, id) VALUES (?, ?, ?, ?, ?, ?, ?, ?)", valores);
        else if (base.ejecutar("UPDATE anuncio SET titulo = ?, texto = ?, usuario = ?, primer_dia = ?, ultimo_dia = ?, desde = ?, hasta = ? WHERE id = ?", valores) == 0)
            throw new ErrorUso("Ese anuncio ya no existe");
    }

    public void borrarAnuncio(long id) {
        base.ejecutar("DELETE FROM anuncio WHERE id = ?", id);
    }

    private List<Anuncio> leer(String sql, Object... valores) {
        return base.consultar(sql, r -> new Anuncio(r.getLong(1), r.getString(2), r.getString(3), r.getString(4) == null ? null : r.getLong(4),
                LocalDate.parse(r.getString(5)), LocalDate.parse(r.getString(6)), LocalTime.parse(r.getString(7)), LocalTime.parse(r.getString(8))), valores);
    }

    private static void comprobar(String titulo, LocalTime desde, LocalTime hasta) {
        if (titulo.isBlank()) throw new ErrorUso("Falta el título");
        if (hasta.isBefore(desde)) throw new ErrorUso("La hora final es anterior a la inicial");
    }
}
