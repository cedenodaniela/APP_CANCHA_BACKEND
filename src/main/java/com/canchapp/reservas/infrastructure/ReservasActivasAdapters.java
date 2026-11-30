package com.canchapp.reservas.infrastructure;

import com.canchapp.canchas.domain.ReservasActivasDeCancha;
import com.canchapp.horarios.domain.ReservasActivasEnHorario;
import com.canchapp.reservas.domain.ReservaRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.LocalDate;

/**
 * Implementa los puertos con los que {@code canchas} y {@code horarios} avisan antes de desactivar
 * una cancha (RF-04) o bloquear un horario (RF-05) que tiene reservas activas. Hasta RF-07
 * respondían siempre 0.
 */
@Configuration
public class ReservasActivasAdapters {

    @Bean
    public ReservasActivasDeCancha reservasActivasDeCancha(ReservaRepository reservas, Clock reloj) {
        return canchaId -> reservas.contarActivasDeCancha(canchaId, LocalDate.now(reloj));
    }

    @Bean
    public ReservasActivasEnHorario reservasActivasEnHorario(ReservaRepository reservas) {
        return (canchaId, fecha, inicio, fin) ->
                reservas.contarActivasEnHorario(canchaId, fecha, inicio.minutos(), fin.minutos());
    }
}
