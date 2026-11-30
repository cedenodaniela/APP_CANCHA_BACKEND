package com.canchapp.horarios.domain;

import java.time.LocalDate;

/**
 * Puerto para saber cuántas reservas activas caen en un rango antes de bloquearlo (RF-05).
 * <p>
 * Lo implementa el módulo {@code reservas} (RF-07) con sus reservas activas.
 */
public interface ReservasActivasEnHorario {

    /** @param canchaId {@code null} para contar en todas las canchas */
    int contar(Long canchaId, LocalDate fecha, HoraDelDia inicio, HoraDelDia fin);
}
