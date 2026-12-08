package com.canchapp.usuarios.infrastructure;

import com.canchapp.usuarios.domain.EnviadorCorreoInvitacion;
import com.canchapp.usuarios.domain.TokenRecuperacion;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;

/**
 * Envía por SMTP la invitación a un administrador nuevo (RF-22), en texto y en HTML con un botón.
 * El enlace nunca se escribe en el log.
 */
@Component
public class CorreoInvitacionSmtp implements EnviadorCorreoInvitacion {

    private static final Logger LOG = LoggerFactory.getLogger(CorreoInvitacionSmtp.class);
    private static final String ASUNTO = "Te invitaron a administrar CanchApp";

    private final JavaMailSender smtp;
    private final String remitente;

    public CorreoInvitacionSmtp(JavaMailSender smtp, @Value("${canchapp.correo.remitente}") String remitente) {
        this.smtp = smtp;
        this.remitente = remitente;
    }

    @Override
    public boolean enviar(String email, String nombre, String enlace) {
        try {
            MimeMessage mensaje = smtp.createMimeMessage();
            MimeMessageHelper ayuda = new MimeMessageHelper(mensaje, true, StandardCharsets.UTF_8.name());
            ayuda.setFrom(remitente);
            ayuda.setTo(email);
            ayuda.setSubject(ASUNTO);
            ayuda.setText(texto(nombre, enlace), html(nombre, enlace));
            smtp.send(mensaje);
            return true;
        } catch (MessagingException | MailException e) {
            LOG.error("No se pudo enviar el correo de invitación: {}", e.getMessage());
            return false;
        }
    }

    private static long minutos() {
        return TokenRecuperacion.VIGENCIA.toMinutes();
    }

    static String texto(String nombre, String enlace) {
        return """
                Hola, %s:

                Te crearon una cuenta de administrador en CanchApp, del Complejo Deportivo Calceta.
                Para empezar, crea tu contraseña en este enlace:

                %s

                El enlace vence en %d minutos y sirve una sola vez. Si vence, pide que te reenvíen la invitación.

                Complejo Deportivo Calceta
                """.formatted(nombre, enlace, minutos());
    }

    static String html(String nombre, String enlace) {
        return """
                <div style="font-family:Roboto,Arial,sans-serif;color:#1b2635;max-width:480px">
                  <h2 style="color:#1f6b3b">Bienvenido al panel de CanchApp</h2>
                  <p>Hola, %s:</p>
                  <p>Te crearon una cuenta de administrador en CanchApp, del Complejo Deportivo Calceta.
                     Para empezar, crea tu contraseña.</p>
                  <p><a href="%s" target="_blank" rel="noopener noreferrer" style="display:inline-block;padding:12px 20px;border-radius:24px;
                     background:#1f6b3b;color:#ffffff;text-decoration:none;font-weight:600">Crear mi contraseña</a></p>
                  <p style="color:#4c5a6b">El enlace vence en %d minutos y sirve una sola vez.
                     Si vence, pide que te reenvíen la invitación.</p>
                  <p style="color:#4c5a6b">Complejo Deportivo Calceta</p>
                </div>
                """.formatted(HtmlUtils.htmlEscape(nombre), HtmlUtils.htmlEscape(enlace), minutos());
    }
}
