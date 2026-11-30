package com.canchapp.pagos.application;

import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaModificadaException;
import com.canchapp.reservas.domain.ReservaNoEncontradaException;
import com.canchapp.reservas.domain.ReservaRepository;

/**
 * Lo que hace el administrador en el complejo con una reserva en efectivo (RF-10): registrar que el
 * cliente pagó, o que no llegó.
 * <p>
 * Las dos transiciones salen de {@code CONFIRMADA} y las valida la entidad {@link Reserva}. Una
 * inasistencia cuenta para RN-08: si la política está activa, el cliente queda limitado a transferencia
 * en sus próximas reservas.
 *
 * @see "RN-08 · inasistencia en efectivo"
 */
public class CobrarEfectivoUseCase {

    private final ReservaRepository reservas;

    public CobrarEfectivoUseCase(ReservaRepository reservas) {
        this.reservas = reservas;
    }

    /**
     * CONFIRMADA → PAGADA: el cliente pagó en el complejo.
     *
     * @throws ReservaNoEncontradaException si no existe
     * @throws ReservaInvalidaException     {@code TRANSICION_INVALIDA} si no está confirmada en efectivo
     * @throws ReservaModificadaException   si otra persona la cambió mientras tanto
     */
    public Reserva registrarPago(Long reservaId) {
        return reservas.guardar(buscar(reservaId).registrarPagoEfectivo());
    }

    /**
     * CONFIRMADA → NO_ASISTIO: el cliente no llegó (RN-08).
     *
     * @see #registrarPago
     */
    public Reserva marcarInasistencia(Long reservaId) {
        return reservas.guardar(buscar(reservaId).marcarInasistencia());
    }

    private Reserva buscar(Long reservaId) {
        return reservas.buscar(reservaId).orElseThrow(ReservaNoEncontradaException::new);
    }
}
