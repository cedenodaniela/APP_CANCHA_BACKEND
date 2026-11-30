package com.canchapp.pagos.domain;

/** Por qué cambió el saldo a favor de un cliente. */
public enum TipoMovimientoSaldo {
    /** Se canceló una reserva y lo pagado pasó a saldo (RN-09). Suma. */
    CANCELACION,
    /** Se usó saldo para pagar una reserva (RF-11). Resta. */
    USO,
    /** Se devolvió el saldo usado en una reserva que expiró o fue rechazada (RF-11, RF-13). Suma. */
    DEVOLUCION;

    /** Si el movimiento aumenta el saldo. */
    public boolean suma() {
        return this != USO;
    }
}
