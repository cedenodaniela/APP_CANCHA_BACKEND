package com.canchapp.reservas.infrastructure;

import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.horarios.domain.BloqueoRepository;
import com.canchapp.horarios.domain.HorarioRepository;
import com.canchapp.horarios.domain.TarifaRepository;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.reservas.application.AvisarExpiracionUseCase;
import com.canchapp.reservas.application.CerrarEfectivoVencidoUseCase;
import com.canchapp.reservas.application.CompletarReservasUseCase;
import com.canchapp.reservas.application.ConsultarAgendaSemanalUseCase;
import com.canchapp.reservas.application.ConsultarAgendaUseCase;
import com.canchapp.reservas.application.ConsultarDisponibilidadUseCase;
import com.canchapp.reservas.application.ConsultarPagoEfectivoUseCase;
import com.canchapp.reservas.application.ExpirarReservasUseCase;
import com.canchapp.reservas.application.RecordarPartidoUseCase;
import com.canchapp.reservas.application.ConsultarReservasUseCase;
import com.canchapp.reservas.application.ReservarCanchaUseCase;
import com.canchapp.reservas.domain.SaldoDeReservas;
import com.canchapp.shared.domain.Transacciones;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.usuarios.domain.UsuarioRepository;
import org.springframework.beans.factory.annotation.Value;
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
                                                       ConfiguracionRepository configuracion, SaldoDeReservas saldo,
                                                       Notificador notificador, Transacciones transacciones,
                                                       Clock reloj) {
        return new ReservarCanchaUseCase(disponibilidad, reservas, configuracion, saldo, notificador, transacciones,
                reloj);
    }

    @Bean
    public ConsultarPagoEfectivoUseCase consultarPagoEfectivoUseCase(ReservaRepository reservas,
                                                                     ConfiguracionRepository configuracion) {
        return new ConsultarPagoEfectivoUseCase(reservas, configuracion);
    }

    @Bean
    public ConsultarReservasUseCase consultarReservasUseCase(ReservaRepository reservas, CanchaRepository canchas,
                                                             ConfiguracionRepository configuracion, Clock reloj) {
        return new ConsultarReservasUseCase(reservas, canchas, configuracion, reloj);
    }

    // ------------------------------------------------------------ Procesos automáticos (RF-13)

    @Bean
    public ExpirarReservasUseCase expirarReservasUseCase(ReservaRepository reservas, SaldoDeReservas saldo,
                                                         Transacciones transacciones, Notificador notificador,
                                                         CanchaRepository canchas, Clock reloj) {
        return new ExpirarReservasUseCase(reservas, saldo, transacciones, notificador, canchas, reloj);
    }

    @Bean
    public AvisarExpiracionUseCase avisarExpiracionUseCase(ReservaRepository reservas, Notificador notificador,
                                                           CanchaRepository canchas, Clock reloj,
                                                           @Value("${canchapp.avisos.minutos-antes-de-expirar:5}") int minutos) {
        return new AvisarExpiracionUseCase(reservas, notificador, canchas, reloj, minutos);
    }

    @Bean
    public RecordarPartidoUseCase recordarPartidoUseCase(ReservaRepository reservas, Notificador notificador,
                                                         CanchaRepository canchas, Clock reloj,
                                                         @Value("${canchapp.avisos.horas-antes-del-partido:2}") int horas) {
        return new RecordarPartidoUseCase(reservas, notificador, canchas, reloj, horas);
    }

    @Bean
    public CompletarReservasUseCase completarReservasUseCase(ReservaRepository reservas, Clock reloj) {
        return new CompletarReservasUseCase(reservas, reloj);
    }

    @Bean
    public CerrarEfectivoVencidoUseCase cerrarEfectivoVencidoUseCase(ReservaRepository reservas, Notificador notificador,
                                                                     CanchaRepository canchas, Clock reloj) {
        return new CerrarEfectivoVencidoUseCase(reservas, notificador, canchas, reloj);
    }

    @Bean
    public ConsultarAgendaUseCase consultarAgendaUseCase(ReservaRepository reservas, CanchaRepository canchas,
                                                         BloqueoRepository bloqueos, UsuarioRepository usuarios,
                                                         Clock reloj) {
        return new ConsultarAgendaUseCase(reservas, canchas, bloqueos, usuarios, reloj);
    }

    @Bean
    public ConsultarAgendaSemanalUseCase consultarAgendaSemanalUseCase(
            ReservaRepository reservas, CanchaRepository canchas, BloqueoRepository bloqueos, HorarioRepository horarios,
            UsuarioRepository usuarios, ConfiguracionRepository configuracion, Clock reloj) {
        return new ConsultarAgendaSemanalUseCase(reservas, canchas, bloqueos, horarios, usuarios, configuracion, reloj);
    }
}
