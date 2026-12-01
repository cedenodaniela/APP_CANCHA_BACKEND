package com.canchapp.notificaciones.infrastructure;

import com.canchapp.notificaciones.application.ConsultarAvisosUseCase;
import com.canchapp.notificaciones.application.RegistrarDispositivoUseCase;
import com.canchapp.notificaciones.domain.AvisoRepository;
import com.canchapp.notificaciones.domain.DispositivoRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Declara los casos de uso del módulo {@code notificaciones} como beans de Spring (AGENTS.md §4). */
@Configuration
public class ConfiguracionNotificaciones {

    @Bean
    public ConsultarAvisosUseCase consultarAvisosUseCase(AvisoRepository avisos) {
        return new ConsultarAvisosUseCase(avisos);
    }

    @Bean
    public RegistrarDispositivoUseCase registrarDispositivoUseCase(DispositivoRepository dispositivos, Clock reloj) {
        return new RegistrarDispositivoUseCase(dispositivos, reloj);
    }
}
