package cuadro.smtp;

import cuadro.avisos.Cartero;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.util.Date;
import java.util.Properties;

/** Entrega los correos a un servidor SMTP. */
public final class CarteroSmtp implements Cartero {
    private static final String ESPERA = "15000";

    @Override
    public void enviar(Servidor s, Mensaje m) throws Exception {
        Properties p = new Properties();
        for (String limite : new String[] {"connectiontimeout", "timeout", "writetimeout"}) p.setProperty("mail.smtp." + limite, ESPERA);
        p.setProperty("mail.smtp.ssl.enable", String.valueOf(s.seguridad() == Seguridad.TLS));
        p.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        // Con STARTTLS se exige: si el servidor no lo ofrece, no se envía nada sin cifrar.
        p.setProperty("mail.smtp.starttls.enable", String.valueOf(s.seguridad() == Seguridad.STARTTLS));
        p.setProperty("mail.smtp.starttls.required", String.valueOf(s.seguridad() == Seguridad.STARTTLS));
        p.setProperty("mail.smtp.auth", String.valueOf(!s.usuario().isEmpty()));
        p.setProperty("mail.smtp.localhost", "localhost");
        Session sesion = Session.getInstance(p);
        MimeMessage mensaje = new MimeMessage(sesion);
        mensaje.setFrom(new InternetAddress(s.remitente(), true));
        for (String para : m.para()) mensaje.addRecipient(Message.RecipientType.TO, new InternetAddress(para, true));
        mensaje.setSubject(m.asunto().replaceAll("\\p{Cntrl}+", " "), "UTF-8");
        mensaje.setText(m.html(), "UTF-8", "html");
        mensaje.setSentDate(new Date());
        try (Transport transporte = sesion.getTransport("smtp")) {
            if (s.usuario().isEmpty()) transporte.connect(s.servidor(), s.puerto(), null, null);
            else transporte.connect(s.servidor(), s.puerto(), s.usuario(), s.clave());
            mensaje.saveChanges();
            transporte.sendMessage(mensaje, mensaje.getAllRecipients());
        }
    }
}
