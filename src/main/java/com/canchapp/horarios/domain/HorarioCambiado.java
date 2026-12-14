package com.canchapp.horarios.domain;

import java.time.LocalDate;

/**
 * Hecho: se creó o se quitó un bloqueo y cambió el horario disponible de ese día (RF-05, RNF-14).
 * <p>
 * Lo produce la persistencia de los bloqueos; quien lo escucha avisa a los clientes abiertos para que
 * la grilla de horarios, la agenda y la lista de bloqueos se recarguen sin que nadie actualice.
 *
 * @param canchaId cancha afectada, o {@code null} si el bloqueo es de todo el complejo
 * @param fecha    día cuyo horario cambió
 */
public record HorarioCambiado(Long canchaId, LocalDate fecha) {
}
