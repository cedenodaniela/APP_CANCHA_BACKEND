package com.canchapp.notificaciones.domain;

/** De qué trata un aviso. RF-13 agrega los de expiración y el recordatorio del partido. */
public enum TipoAviso {
    /** El administrador aprobó el comprobante: la reserva quedó PAGADA (RF-09). */
    PAGO_APROBADO,
    /** El administrador rechazó el comprobante: la reserva quedó RECHAZADA y el horario libre (RN-06). */
    COMPROBANTE_RECHAZADO
}
