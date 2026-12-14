package com.canchapp.notificaciones.domain;

/**
 * De qué trata un aviso (RF-09, RF-13, RF-16).
 * <p>
 * Al cliente: reserva confirmada ({@link #PAGO_APROBADO}), comprobante rechazado, reserva por expirar y
 * expirada, recordatorio del partido y saldo agregado. Al administrador: nueva reserva, comprobante por
 * verificar, cancelación, alerta de «cliente quiere cancelar una reserva en verificación» y reserva en
 * efectivo por cerrar.
 */
public enum TipoAviso {
    /** El administrador aprobó el comprobante: la reserva quedó PAGADA (RF-09). */
    PAGO_APROBADO,
    /** El administrador rechazó el comprobante: la reserva quedó RECHAZADA y el horario libre (RN-06). */
    COMPROBANTE_RECHAZADO,
    /** Faltan pocos minutos para que venza el plazo del comprobante (RF-13). Una vez por reserva. */
    POR_EXPIRAR,
    /** El plazo del comprobante venció: la reserva expiró y el horario quedó libre (RF-13). Una vez por reserva. */
    RESERVA_EXPIRADA,
    /** Recordatorio antes del partido (RF-13). Una vez por reserva. */
    RECORDATORIO_PARTIDO,
    /** Al cliente: se acreditó saldo a favor por una cancelación (RN-09). */
    SALDO_AGREGADO,
    /**
     * Para el administrador: un cliente quiso cancelar una reserva cuyo comprobante está en verificación
     * (RN-11). Hay que revisarlo primero.
     */
    ALERTA_CANCELACION,
    /** Para el administrador: un cliente hizo una reserva. */
    NUEVA_RESERVA,
    /** Para el administrador: un cliente subió un comprobante y espera la verificación (RF-09). */
    COMPROBANTE_POR_VERIFICAR,
    /** Para el administrador: un cliente canceló una reserva y el horario quedó libre (RF-12). */
    RESERVA_CANCELADA,
    /**
     * Para el administrador: terminó una reserva en efectivo sin pago ni inasistencia registrados y quedó
     * «Por cerrar» (RF-10, RF-13, DERCAS 0.8).
     */
    RESERVA_POR_CERRAR
}
