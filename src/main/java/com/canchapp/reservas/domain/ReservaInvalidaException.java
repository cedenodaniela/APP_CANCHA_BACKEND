package com.canchapp.reservas.domain;

import com.canchapp.shared.domain.ExcepcionNegocio;

/**
 * Una regla de la reserva no se cumple: bloques inválidos (RN-01), una transición de estado que no
 * existe, una cancelación fuera de plazo (RN-09) o un rechazo sin motivo (RN-06).
 */
public class ReservaInvalidaException extends ExcepcionNegocio {

    public ReservaInvalidaException(String codigo, String mensaje, Tipo tipo) {
        super(codigo, mensaje, tipo);
    }

    /** Datos de la reserva que no cumplen una regla. */
    public static ReservaInvalidaException datos(String mensaje) {
        return new ReservaInvalidaException("RESERVA_INVALIDA", mensaje, Tipo.DATOS_INVALIDOS);
    }

    /** La reserva no puede pasar a ese estado desde el que tiene. */
    public static ReservaInvalidaException transicion(EstadoReserva actual, String accion) {
        return new ReservaInvalidaException("TRANSICION_INVALIDA",
                "No se puede " + accion + " una reserva en estado " + actual + ".", Tipo.CONFLICTO);
    }

    /** «No asistió» antes de la hora de inicio: el cliente todavía puede llegar (RF-10, DERCAS 0.8). */
    public static ReservaInvalidaException partidoNoInicia() {
        return new ReservaInvalidaException("PARTIDO_NO_INICIA",
                "Todavía no es la hora de inicio: la inasistencia se marca cuando el partido ya empezó.", Tipo.CONFLICTO);
    }

    /**
     * El comprobante ya fue aprobado o rechazado por otro administrador o desde la otra plataforma
     * (RF-20). Conserva el código {@code TRANSICION_INVALIDA}: la app y el panel recargan la lista con él.
     */
    public static ReservaInvalidaException comprobanteYaVerificado() {
        return new ReservaInvalidaException("TRANSICION_INVALIDA", "Este comprobante ya fue verificado.",
                Tipo.CONFLICTO);
    }
}
