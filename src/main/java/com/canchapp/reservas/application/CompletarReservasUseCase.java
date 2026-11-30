package com.canchapp.reservas.application;

import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Proceso automático 4 (RF-13): pasa a {@code COMPLETADA} las reservas {@code PAGADA} cuyo horario ya
 * terminó. Incluye las de días anteriores, por si el servidor estuvo apagado.
 * <p>
 * Es idempotente: una reserva completada ya no sale en la consulta.
 */
public class CompletarReservasUseCase {

    private static final System.Logger LOG = System.getLogger(CompletarReservasUseCase.class.getName());
    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");

    private final ReservaRepository reservas;
    private final Clock reloj;

    public CompletarReservasUseCase(ReservaRepository reservas, Clock reloj) {
        this.reservas = reservas;
        this.reloj = reloj;
    }

    /** @return cuántas reservas completó en esta ejecución */
    public int ejecutar() {
        Instant ahora = reloj.instant();
        int completadas = 0;
        for (Reserva r : reservas.buscarPorEstadoHasta(EstadoReserva.PAGADA, LocalDate.ofInstant(ahora, ZONA))) {
            if (ahora.isBefore(r.fin())) {
                continue;
            }
            try {
                reservas.guardar(r.completar(ahora));
                completadas++;
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "No se pudo completar la reserva " + r.getId(), e);
            }
        }
        return completadas;
    }
}
