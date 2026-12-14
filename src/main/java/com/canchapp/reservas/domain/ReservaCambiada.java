package com.canchapp.reservas.domain;

import java.time.LocalDate;

/**
 * Hecho: una reserva se creó o cambió de estado y el cambio ya quedó guardado (RNF-14).
 * <p>
 * Lo produce la persistencia cada vez que guarda una reserva; quien lo escucha avisa a los clientes
 * abiertos (panel web y app) para que recarguen lo que muestran sin que el usuario actualice. Como
 * subir, aprobar o rechazar un comprobante también cambia la reserva, este hecho cubre los cambios
 * de comprobantes.
 *
 * @param reservaId reserva que cambió
 * @param clienteId dueño de la reserva: solo él recibe el aviso privado
 * @param canchaId  cancha cuyo horario pudo cambiar
 * @param fecha     día cuyo horario pudo cambiar
 * @param estado    estado en que quedó la reserva
 */
public record ReservaCambiada(Long reservaId, Long clienteId, Long canchaId, LocalDate fecha, EstadoReserva estado) {

    /** El hecho que corresponde a una reserva recién guardada. */
    public static ReservaCambiada de(Reserva reserva) {
        return new ReservaCambiada(reserva.getId(), reserva.getClienteId(), reserva.getCanchaId(),
                reserva.getFecha(), reserva.getEstado());
    }
}
