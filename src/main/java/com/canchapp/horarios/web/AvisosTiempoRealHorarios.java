package com.canchapp.horarios.web;

import com.canchapp.horarios.domain.HorarioCambiado;
import com.canchapp.shared.infrastructure.tiemporeal.DestinosTiempoReal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Avisa por STOMP que un bloqueo cambió el horario de un día (RF-05, RNF-14).
 * <p>
 * Usa el mismo destino y la misma forma que los cambios de reservas, {@code {canchaId, fecha}}, así
 * que el panel y la app recargan la grilla, la agenda y la lista de bloqueos sin cambios de contrato.
 * {@code canchaId} llega en {@code null} cuando el bloqueo es de todo el complejo.
 */
@Component
public class AvisosTiempoRealHorarios {

    private static final Logger LOG = LoggerFactory.getLogger(AvisosTiempoRealHorarios.class);

    private final SimpMessagingTemplate mensajes;

    public AvisosTiempoRealHorarios(SimpMessagingTemplate mensajes) {
        this.mensajes = mensajes;
    }

    /** Después de confirmar el cambio; {@code fallbackExecution} cubre los guardados fuera de transacción. */
    @TransactionalEventListener(fallbackExecution = true)
    public void alCambiarHorario(HorarioCambiado cambio) {
        try {
            mensajes.convertAndSend(DestinosTiempoReal.DISPONIBILIDAD,
                    new CambioHorarioMensaje(cambio.canchaId(), cambio.fecha().toString()));
        } catch (MessagingException e) {
            LOG.warn("No se pudo avisar por tiempo real el cambio de horario del {}", cambio.fecha(), e);
        }
    }

    /**
     * @param canchaId {@code null} si el cambio es de todo el complejo
     * @param fecha    día en formato ISO ({@code 2026-12-14})
     */
    public record CambioHorarioMensaje(Long canchaId, String fecha) {
    }
}
