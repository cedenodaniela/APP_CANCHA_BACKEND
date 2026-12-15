package com.canchapp.notificaciones.web;

import com.canchapp.notificaciones.domain.AvisoGuardado;
import com.canchapp.notificaciones.web.AvisoController.AvisoRespuesta;
import com.canchapp.shared.infrastructure.tiemporeal.DestinosTiempoReal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Lleva cada aviso nuevo a su dueño por STOMP, con el mismo cuerpo de {@code GET /avisos}, para que el panel
 * lo muestre flotando sin recargar (RF-16, DERCAS 0.9). Solo el dueño lo recibe: es un destino de usuario.
 */
@Component
public class AvisosEnVivo {

    private static final Logger LOG = LoggerFactory.getLogger(AvisosEnVivo.class);

    private final SimpMessagingTemplate mensajes;

    public AvisosEnVivo(SimpMessagingTemplate mensajes) {
        this.mensajes = mensajes;
    }

    /** Después de confirmar la transacción: un aviso que se deshizo no se muestra. */
    @TransactionalEventListener(fallbackExecution = true)
    public void alGuardar(AvisoGuardado guardado) {
        var a = guardado.aviso();
        try {
            mensajes.convertAndSendToUser(String.valueOf(a.usuarioId()), DestinosTiempoReal.AVISOS_PROPIOS,
                    new AvisoRespuesta(guardado.id(), a.tipo(), a.titulo(), a.mensaje(), a.reservaId(), a.creadoEn(),
                            false));
        } catch (MessagingException e) {
            LOG.warn("No se pudo enviar en vivo el aviso {} al usuario {}", a.tipo(), a.usuarioId(), e);
        }
    }
}
