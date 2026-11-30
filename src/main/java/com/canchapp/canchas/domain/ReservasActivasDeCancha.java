package com.canchapp.canchas.domain;

/**
 * Puerto para saber cuántas reservas activas tiene una cancha, antes de desactivarla (RF-04).
 * <p>
 * Lo implementa el módulo {@code reservas} (RF-07) con sus reservas activas.
 */
public interface ReservasActivasDeCancha {

    /** Reservas en PENDIENTE_COMPROBANTE, EN_VERIFICACION, CONFIRMADA o PAGADA de esa cancha. */
    int contar(Long canchaId);
}
