package com.canchapp.reservas.infrastructure;

import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.horarios.domain.BloqueoRepository;
import com.canchapp.horarios.domain.HorarioRepository;
import com.canchapp.horarios.domain.TarifaRepository;
import com.canchapp.reservas.application.ConsultarDisponibilidadUseCase;
import com.canchapp.reservas.application.ConsultarReservasUseCase;
import com.canchapp.reservas.application.ReservarCanchaUseCase;
import com.canchapp.reservas.domain.ReservaRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Declara los casos de uso del módulo {@code reservas} como beans de Spring. Los casos de uso son
 * Java puro (AGENTS.md §4): Spring se agrega aquí, en infraestructura.
 */
@Configuration
public class ConfiguracionReservas {

    @Bean
    public ConsultarDisponibilidadUseCase consultarDisponibilidadUseCase(HorarioRepository horarios,
                                                                           TarifaRepository tarifas,
                                                                           BloqueoRepository bloqueos,
                                                                           ReservaRepository reservas,
                                                                           CanchaRepository canchas,
                                                                           ConfiguracionRepository configuracion,
                                                                           Clock reloj) {
        return new ConsultarDisponibilidadUseCase(horarios, tarifas, bloqueos, reservas, canchas, configuracion,
                reloj);
    }

    @Bean
    public ReservarCanchaUseCase reservarCanchaUseCase(ConsultarDisponibilidadUseCase disponibilidad,
                                                       ReservaRepository reservas,
                                                       ConfiguracionRepository configuracion, Clock reloj) {
        return new ReservarCanchaUseCase(disponibilidad, reservas, configuracion, reloj);
    }

    @Bean
    public ConsultarReservasUseCase consultarReservasUseCase(ReservaRepository reservas, CanchaRepository canchas,
                                                             ConfiguracionRepository configuracion, Clock reloj) {
        return new ConsultarReservasUseCase(reservas, canchas, configuracion, reloj);
    }
}
