package com.canchapp.reservas.domain;

/**
 * Puerto para devolver el saldo a favor que usó una reserva cuando expira (RF-13, RN-10).
 * <p>
 * Lo implementa el módulo {@code pagos} con RF-11 (iteración 3). Hasta entonces ninguna reserva usa
 * saldo y la implementación no hace nada.
 */
public interface DevolucionSaldo {

    void devolverSaldoUsado(Reserva reserva);
}
