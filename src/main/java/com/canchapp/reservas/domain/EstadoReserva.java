package com.canchapp.reservas.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Estados de una reserva (AGENTS.md §5, DERCAS §7.2, Figura 7).
 *
 * <pre>
 * PENDIENTE_COMPROBANTE → EN_VERIFICACION → PAGADA → COMPLETADA
 * PENDIENTE_COMPROBANTE → EXPIRADA            (pasa el tiempo para subir el comprobante)
 * EN_VERIFICACION       → RECHAZADA           (el administrador rechaza)
 * CONFIRMADA (efectivo) → PAGADA | NO_ASISTIO   (NO_ASISTIO solo desde la hora de inicio)
 * CONFIRMADA            → POR_CERRAR          (terminó el horario sin pago ni inasistencia)
 * POR_CERRAR            → COMPLETADA | NO_ASISTIO
 * PENDIENTE_COMPROBANTE | CONFIRMADA | PAGADA → CANCELADA   (dentro del plazo)
 * </pre>
 */
public enum EstadoReserva {
    PENDIENTE_COMPROBANTE,
    EN_VERIFICACION,
    CONFIRMADA,
    /**
     * Reserva en efectivo cuyo horario terminó sin que el administrador registrara el pago ni la
     * inasistencia (DERCAS 0.8). Se le avisa para que la cierre; sigue contando para RN-07.
     */
    POR_CERRAR,
    PAGADA,
    COMPLETADA,
    EXPIRADA,
    RECHAZADA,
    NO_ASISTIO,
    CANCELADA;

    /**
     * Estados que ocupan el horario: nadie más puede reservar esos bloques (RN-04). {@code POR_CERRAR}
     * ya está en el pasado, pero sigue activa hasta que el administrador la cierre: el cliente la ve
     * entre sus reservas activas y cuenta para RN-07.
     */
    private static final Set<EstadoReserva> ACTIVOS = EnumSet.of(PENDIENTE_COMPROBANTE, EN_VERIFICACION, CONFIRMADA,
            POR_CERRAR, PAGADA);

    /** Reservas en efectivo que todavía no se pagan: las que cuenta RN-07. */
    private static final Set<EstadoReserva> EFECTIVO_POR_PAGAR = EnumSet.of(CONFIRMADA, POR_CERRAR);

    /** @see "RN-04 · solo se bloquea el horario en PENDIENTE_COMPROBANTE, EN_VERIFICACION, CONFIRMADA, POR_CERRAR y PAGADA" */
    public boolean bloqueaHorario() {
        return ACTIVOS.contains(this);
    }

    /** Los estados de una reserva en efectivo que todavía no se paga (RN-07). */
    public static Set<EstadoReserva> efectivoPorPagar() {
        return EnumSet.copyOf(EFECTIVO_POR_PAGAR);
    }

    /** Los estados que ocupan el horario, para las consultas de los adaptadores. */
    public static Set<EstadoReserva> activos() {
        return EnumSet.copyOf(ACTIVOS);
    }

    /** Los estados en que la reserva ya terminó o se cerró: forman el historial del cliente (RF-14). */
    public static Set<EstadoReserva> cerrados() {
        return EnumSet.complementOf(EnumSet.copyOf(ACTIVOS));
    }
}
