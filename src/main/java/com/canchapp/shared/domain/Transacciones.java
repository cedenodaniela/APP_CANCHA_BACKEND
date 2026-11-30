package com.canchapp.shared.domain;

import java.util.function.Supplier;

/**
 * Puerto para que un caso de uso haga varios cambios como uno solo: o se guardan todos o ninguno. Por
 * ejemplo, cancelar una reserva y acreditar su saldo (RF-12).
 * <p>
 * Los casos de uso son Java puro: no conocen Spring ni la base de datos; la infraestructura decide cómo
 * se abre la transacción.
 */
public interface Transacciones {

    /** Ejecuta el bloque en una transacción. Si lanza una excepción, se deshace todo y la excepción sigue. */
    <T> T enTransaccion(Supplier<T> bloque);
}
