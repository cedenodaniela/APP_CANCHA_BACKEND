package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.horarios.domain.Bloqueo;
import com.canchapp.horarios.domain.BloqueoRepository;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.reservas.application.ConsultarAgendaUseCase.Agenda;
import com.canchapp.reservas.application.ConsultarAgendaUseCase.CanchaDelDia;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.usuarios.domain.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Reservas · agenda del día (RF-15)")
class ConsultarAgendaUseCaseTest {

    private static final Instant AHORA = Instant.parse("2026-11-28T15:00:00Z");
    private static final LocalDate HOY = LocalDate.of(2026, 11, 28);

    private ReservaRepository reservas;
    private CanchaRepository canchas;
    private BloqueoRepository bloqueos;
    private UsuarioRepository usuarios;
    private ConsultarAgendaUseCase agenda;

    @BeforeEach
    void preparar() {
        reservas = mock(ReservaRepository.class);
        canchas = mock(CanchaRepository.class);
        bloqueos = mock(BloqueoRepository.class);
        usuarios = mock(UsuarioRepository.class);
        when(canchas.findAll()).thenReturn(List.of(cancha(2L, "Cancha 2", true), cancha(1L, "Cancha 1", true),
                cancha(3L, "Cancha 3", false)));
        when(usuarios.findById(any())).thenReturn(Optional.empty());
        when(bloqueos.findDesde(HOY)).thenReturn(List.of());
        agenda = new ConsultarAgendaUseCase(reservas, canchas, bloqueos, usuarios,
                Clock.fixed(AHORA, ZoneId.of("America/Guayaquil")));
    }

    private static Cancha cancha(Long id, String nombre, boolean activa) {
        return Cancha.reconstituir(id, nombre, "Sintético", 30, 50, null, activa, AHORA, AHORA);
    }

    private static Reserva reserva(long id, long cancha, int inicio, EstadoReserva estado) {
        return Reserva.reconstituir(id, 7L, cancha, HOY, inicio, inicio + 60, MetodoPago.TRANSFERENCIA,
                new BigDecimal("20.00"), estado, AHORA, null, null);
    }

    @Test
    @DisplayName("dadas reservas de dos canchas, cuando se pide la agenda de hoy, entonces salen por cancha y en orden de hora")
    void porCanchaYHora() {
        when(reservas.buscarPorEstadosEntre(eq(ConsultarAgendaUseCase.EN_AGENDA), eq(HOY), eq(HOY))).thenReturn(List.of(
                reserva(1, 1, 18 * 60, EstadoReserva.PAGADA),
                reserva(2, 1, 10 * 60, EstadoReserva.CONFIRMADA),
                reserva(3, 2, 12 * 60, EstadoReserva.EN_VERIFICACION)));

        Agenda a = agenda.ejecutar(null);

        assertThat(a.fecha()).isEqualTo(HOY);
        // Las inactivas sin reservas no salen; el orden es por nombre.
        assertThat(a.canchas()).extracting(CanchaDelDia::nombre).containsExactly("Cancha 1", "Cancha 2");
        assertThat(a.canchas().get(0).reservas()).extracting(d -> d.reserva().getId()).containsExactly(2L, 1L);
    }

    @Test
    @DisplayName("dada una cancha inactiva con una reserva ese día, cuando se pide la agenda, entonces también sale")
    void inactivaConReservas() {
        when(reservas.buscarPorEstadosEntre(any(), eq(HOY), eq(HOY)))
                .thenReturn(List.of(reserva(1, 3, 10 * 60, EstadoReserva.PAGADA)));

        assertThat(agenda.ejecutar(HOY).canchas()).extracting(CanchaDelDia::nombre).contains("Cancha 3");
    }

    @Test
    @DisplayName("dados un bloqueo de una cancha y otro de todo el complejo, cuando se pide la agenda, entonces cada cancha ve los suyos")
    void bloqueos() {
        when(reservas.buscarPorEstadosEntre(any(), eq(HOY), eq(HOY))).thenReturn(List.of());
        when(bloqueos.findDesde(HOY)).thenReturn(List.of(
                new Bloqueo(1L, 1L, HOY, new HoraDelDia(600), new HoraDelDia(720), "Mantenimiento", AHORA),
                new Bloqueo(2L, null, HOY, new HoraDelDia(1200), new HoraDelDia(1260), "Evento", AHORA),
                new Bloqueo(3L, 1L, HOY.plusDays(1), new HoraDelDia(600), new HoraDelDia(720), "Mañana", AHORA)));

        Agenda a = agenda.ejecutar(HOY);

        assertThat(a.canchas().get(0).bloqueos()).extracting(Bloqueo::id).containsExactly(1L, 2L);
        assertThat(a.canchas().get(1).bloqueos()).extracting(Bloqueo::id).containsExactly(2L);
    }

    @Test
    @DisplayName("dados los estados, cuando se arma la agenda, entonces no incluye los que liberaron el horario")
    void estadosDeLaAgenda() {
        assertThat(ConsultarAgendaUseCase.EN_AGENDA)
                .doesNotContain(EstadoReserva.EXPIRADA, EstadoReserva.RECHAZADA, EstadoReserva.CANCELADA)
                .contains(EstadoReserva.CONFIRMADA, EstadoReserva.PAGADA, EstadoReserva.NO_ASISTIO);
    }
}
