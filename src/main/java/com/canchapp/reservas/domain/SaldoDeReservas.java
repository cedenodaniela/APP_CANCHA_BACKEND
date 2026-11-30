package com.canchapp.reservas.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Puerto con el que el módulo de reservas usa el saldo a favor del cliente (RF-11). Lo implementa el
 * módulo {@code pagos}, dueño del saldo.
 *
 * @see "RN-10 · el saldo solo se usa en reservas y nunca es negativo"
 */
public interface SaldoDeReservas {

    /** El saldo a favor que el cliente puede usar ahora. */
    BigDecimal disponible(Long clienteId);

    /**
     * Descuenta saldo para pagar una reserva.
     *
     * @throws SaldoInsuficienteException si el saldo ya no alcanza (por ejemplo, se usó en otra reserva
     *                                    en ese mismo instante)
     */
    void usar(Long clienteId, Long reservaId, BigDecimal monto, Instant ahora);

    /**
     * Devuelve al cliente el saldo que usó en una reserva que no se concretó: expiró (RF-13) o se rechazó
     * su comprobante (RN-06). No hace nada si no usó saldo.
     */
    void devolverUsado(Reserva reserva, Instant ahora);
}
