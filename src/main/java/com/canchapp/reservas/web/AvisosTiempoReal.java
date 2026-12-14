package com.canchapp.reservas.web;

import com.canchapp.reservas.domain.ReservaCambiada;
import com.canchapp.shared.infrastructure.tiemporeal.DestinosTiempoReal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Lleva cada {@link ReservaCambiada} a los clientes abiertos por STOMP (RNF-14).
 * <p>
 * Corre después de confirmar la transacción: si el cambio se deshace (por ejemplo, el horario ya estaba
 * ocupado, RN-04), nadie recibe el aviso. Los mensajes solo dicen qué cambió; el cliente vuelve a pedir
 * los datos a la API, que aplica los permisos y las reglas de siempre.
 * <p>
 * Un fallo al enviar no afecta al cambio, que ya está guardado: se registra y el cliente se pone al día
 * en su próxima recarga o al reconectar.
 */
@Component
public class AvisosTiempoReal {

    private static final Logger LOG = LoggerFactory.getLogger(AvisosTiempoReal.class);

    private final SimpMessagingTemplate mensajes;

    public AvisosTiempoReal(SimpMessagingTemplate mensajes) {
        this.mensajes = mensajes;
    }

    /** {@code fallbackExecution}: también avisa si la reserva se guardó fuera de una transacción. */
    @TransactionalEventListener(fallbackExecution = true)
    public void alCambiarReserva(ReservaCambiada cambio) {
        String fecha = cambio.fecha().toString();
        CambioReservaMensaje reserva = new CambioReservaMensaje(cambio.reservaId(), cambio.canchaId(), fecha,
                cambio.estado().name());
        try {
            mensajes.convertAndSend(DestinosTiempoReal.DISPONIBILIDAD,
                    new CambioDisponibilidadMensaje(cambio.canchaId(), fecha));
            mensajes.convertAndSend(DestinosTiempoReal.ADMINISTRACION_RESERVAS, reserva);
            mensajes.convertAndSendToUser(String.valueOf(cambio.clienteId()), DestinosTiempoReal.RESERVAS_PROPIAS,
                    reserva);
        } catch (MessagingException e) {
            LOG.warn("No se pudo avisar por tiempo real el cambio de la reserva {}", cambio.reservaId(), e);
        }
    }

    /**
     * Aviso a todos los usuarios: cambió el horario de esa cancha en ese día. No lleva datos del cliente.
     *
     * @param fecha día en formato ISO ({@code 2026-12-14})
     */
    public record CambioDisponibilidadMensaje(Long canchaId, String fecha) {
    }

    /**
     * Aviso al administrador y al dueño de la reserva: la reserva se creó o quedó en ese estado.
     *
     * @param fecha  día en formato ISO ({@code 2026-12-14})
     * @param estado nombre de {@code EstadoReserva}
     */
    public record CambioReservaMensaje(Long reservaId, Long canchaId, String fecha, String estado) {
    }
}
