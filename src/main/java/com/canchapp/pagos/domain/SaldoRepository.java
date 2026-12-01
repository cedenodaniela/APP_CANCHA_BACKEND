package com.canchapp.pagos.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Puerto del saldo a favor de los clientes (RF-11, RF-12). Cada cambio del saldo deja un
 * {@link MovimientoSaldo}.
 *
 * @see "RN-10 · no hay reembolsos en dinero; el saldo nunca es negativo"
 */
public interface SaldoRepository {

    /** El saldo actual del cliente; 0 si nunca tuvo. */
    BigDecimal saldoDe(Long clienteId);

    /**
     * Suma al saldo y registra el movimiento.
     *
     * @param tipo {@link TipoMovimientoSaldo#CANCELACION} o {@link TipoMovimientoSaldo#DEVOLUCION}
     * @return el saldo después del crédito
     */
    BigDecimal acreditar(Long clienteId, Long reservaId, TipoMovimientoSaldo tipo, BigDecimal monto, Instant ahora);

    /**
     * Resta del saldo y registra el uso, solo si alcanza: el saldo nunca queda negativo (RN-10), aunque
     * dos reservas lo usen a la vez.
     *
     * @return {@code false} si el saldo no alcanzaba (no se descontó nada)
     */
    boolean debitar(Long clienteId, Long reservaId, BigDecimal monto, Instant ahora);

    /** Suma de los movimientos de ese tipo que originaron esas reservas (RF-17: saldo por cancelaciones). */
    BigDecimal totalPorReservas(TipoMovimientoSaldo tipo, List<Long> reservaIds);

    /** Los últimos movimientos del cliente, del más reciente al más antiguo. */
    List<MovimientoSaldo> ultimosMovimientos(Long clienteId, int cuantos);
}
