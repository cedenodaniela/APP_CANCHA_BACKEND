package com.canchapp.pagos.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Un crédito o un uso del saldo a favor de un cliente (RF-11, RF-12). El monto siempre es positivo:
 * el tipo dice si suma o resta.
 *
 * @param reservaId la reserva que lo originó
 * @see "RN-10 · el saldo solo se usa en reservas y nunca es negativo"
 */
public record MovimientoSaldo(Long id, Long clienteId, Long reservaId, TipoMovimientoSaldo tipo, BigDecimal monto,
                              Instant fecha) {
}
