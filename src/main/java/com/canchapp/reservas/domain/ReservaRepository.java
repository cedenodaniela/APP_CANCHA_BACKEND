package com.canchapp.reservas.domain;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;

/**
 * Puerto de persistencia de las reservas (RF-07).
 * <p>
 * Guardar una reserva también guarda sus bloques de 30 minutos. Mientras la reserva ocupa el
 * horario, la base de datos impide que otra reserva activa tome los mismos bloques (RN-04).
 */
public interface ReservaRepository {

    /**
     * Crea la reserva con sus bloques o actualiza su estado. Si deja de ocupar el horario, sus
     * bloques quedan libres para otras reservas.
     *
     * @throws HorarioOcupadoException si otra reserva activa ya tiene alguno de los bloques (RN-04)
     */
    Reserva guardar(Reserva reserva);

    Optional<Reserva> buscar(Long id);

    /** Minuto de inicio de cada bloque ocupado por una reserva activa de esa cancha y fecha. */
    Set<Integer> minutosOcupados(Long canchaId, LocalDate fecha);

    /**
     * Reservas activas que tienen al menos un bloque en el rango.
     *
     * @param canchaId {@code null} para contar en todas las canchas
     */
    int contarActivasEnHorario(Long canchaId, LocalDate fecha, int minutoInicio, int minutoFin);

    /** Reservas activas de una cancha desde una fecha (para desactivarla, RF-04). */
    int contarActivasDeCancha(Long canchaId, LocalDate desde);
}
