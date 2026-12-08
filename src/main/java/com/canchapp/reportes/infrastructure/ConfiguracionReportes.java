package com.canchapp.reportes.infrastructure;

import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.horarios.domain.BloqueoRepository;
import com.canchapp.horarios.domain.HorarioRepository;
import com.canchapp.horarios.domain.TarifaRepository;
import com.canchapp.pagos.domain.SaldoRepository;
import com.canchapp.reportes.application.ConsultarTableroUseCase;
import com.canchapp.reportes.application.GenerarReporteUseCase;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.usuarios.domain.UsuarioRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Declara los casos de uso del módulo {@code reportes} como beans de Spring (AGENTS.md §4). */
@Configuration
public class ConfiguracionReportes {

    @Bean
    public GenerarReporteUseCase generarReporteUseCase(ReservaRepository reservas, CanchaRepository canchas,
                                                       HorarioRepository horarios, BloqueoRepository bloqueos,
                                                       TarifaRepository tarifas, UsuarioRepository usuarios,
                                                       SaldoRepository saldos, Clock reloj) {
        return new GenerarReporteUseCase(reservas, canchas, horarios, bloqueos, tarifas, usuarios, saldos, reloj);
    }

    @Bean
    public ConsultarTableroUseCase consultarTableroUseCase(GenerarReporteUseCase reportes, ReservaRepository reservas,
                                                           Clock reloj) {
        return new ConsultarTableroUseCase(reportes, reservas, reloj);
    }
}
