package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.configuracion.domain.Complejo;
import com.canchapp.configuracion.domain.ConfiguracionComplejo;
import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.configuracion.domain.PoliticaReserva;
import com.canchapp.configuracion.domain.TipoCuenta;
import com.canchapp.horarios.domain.Bloqueo;
import com.canchapp.horarios.domain.BloqueoRepository;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.horarios.domain.HorarioDia;
import com.canchapp.horarios.domain.HorarioRepository;
import com.canchapp.horarios.domain.HorarioSemanal;
import com.canchapp.reservas.application.ConsultarAgendaSemanalUseCase.AgendaSemanal;
import com.canchapp.reservas.application.ConsultarAgendaSemanalUseCase.ReservaSemana;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.usuarios.domain.Rol;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Reservas · agenda semanal del panel (RF-19)")
class ConsultarAgendaSemanalUseCaseTest {

    /** Sábado 28/11/2026, 10:00 en Calceta. */
    private static final Instant AHORA = Instant.parse("2026-11-28T15:00:00Z");
    private static final LocalDate LUNES = LocalDate.of(2026, 11, 23);
    private static final LocalDate DOMINGO = LocalDate.of(2026, 11, 29);

    private ReservaRepository reservas;
    private CanchaRepository canchas;
    private BloqueoRepository bloqueos;
    private ConsultarAgendaSemanalUseCase semana;

    @BeforeEach
    void preparar() {
        reservas = mock(ReservaRepository.class);
        canchas = mock(CanchaRepository.class);
        bloqueos = mock(BloqueoRepository.class);
        HorarioRepository horarios = mock(HorarioRepository.class);
        UsuarioRepository usuarios = mock(UsuarioRepository.class);
        ConfiguracionRepository configuracion = mock(ConfiguracionRepository.class);
        when(canchas.findAll()).thenReturn(List.of(cancha(2L, "Cancha 2", true), cancha(1L, "Cancha 1", true),
                cancha(3L, "Cancha 3", false)));
        when(horarios.obtener()).thenReturn(HorarioSemanal.de(Arrays.stream(DayOfWeek.values())
                .map(d -> d == DayOfWeek.MONDAY ? HorarioDia.cerrado(d)
                        : new HorarioDia(d, true, new HoraDelDia(600), new HoraDelDia(1440)))
                .toList()));
        when(usuarios.findById(7L)).thenReturn(Optional.of(Usuario.reconstituir(7L, "Ana", "Pérez", "ana@correo.com",
                "0991234567", "hash", Rol.CLIENTE, true, AHORA, AHORA)));
        when(configuracion.obtener()).thenReturn(new ConfiguracionComplejo(
                new Complejo("Complejo", "Calceta", "0969908865", "Banco", TipoCuenta.AHORROS, "1", "Titular"),
                new PoliticaReserva(15, 3, 1, 3, true), AHORA));
        when(bloqueos.findDesde(LUNES)).thenReturn(List.of());
        semana = new ConsultarAgendaSemanalUseCase(reservas, canchas, bloqueos, horarios, usuarios, configuracion,
                Clock.fixed(AHORA, ZoneId.of("America/Guayaquil")));
    }

    private static Cancha cancha(Long id, String nombre, boolean activa) {
        return Cancha.reconstituir(id, nombre, "Sintético", 30, 50, null, activa, AHORA, AHORA);
    }

    private static Reserva reserva(long id, long cancha, LocalDate fecha, int hora, MetodoPago metodo,
                                   EstadoReserva estado) {
        return Reserva.reconstituir(id, 7L, cancha, fecha, hora * 60, hora * 60 + 60, metodo,
                new BigDecimal("25.00"), estado, AHORA, null, null);
    }

    @Test
    @DisplayName("dada cualquier fecha, cuando se pide la semana, entonces va de lunes a domingo con el horario de cada día")
    void lunesADomingo() {
        AgendaSemanal a = semana.ejecutar(LocalDate.of(2026, 11, 26));

        assertThat(a.desde()).isEqualTo(LUNES);
        assertThat(a.hasta()).isEqualTo(DOMINGO);
        assertThat(a.dias()).hasSize(7);
        assertThat(a.dias().get(0).horario().abierto()).isFalse();
        assertThat(a.dias().get(1).horario().apertura().texto()).isEqualTo("10:00");
    }

    @Test
    @DisplayName("dadas reservas de la semana, cuando se pide, entonces trae el cliente y si se puede cancelar o abrir el comprobante")
    void accionesResueltas() {
        when(reservas.buscarPorEstadosEntre(eq(ConsultarAgendaUseCase.EN_AGENDA), eq(LUNES), eq(DOMINGO))).thenReturn(List.of(
                reserva(1, 1, DOMINGO, 18, MetodoPago.EFECTIVO, EstadoReserva.CONFIRMADA),
                reserva(2, 1, LocalDate.of(2026, 11, 28), 12, MetodoPago.EFECTIVO, EstadoReserva.CONFIRMADA),
                reserva(3, 2, DOMINGO, 20, MetodoPago.TRANSFERENCIA, EstadoReserva.EN_VERIFICACION)));

        AgendaSemanal a = semana.ejecutar(null);

        assertThat(a.reservas()).extracting(r -> r.reserva().getId()).containsExactly(2L, 1L, 3L);
        ReservaSemana hoyALas12 = a.reservas().get(0);
        ReservaSemana domingoEfectivo = a.reservas().get(1);
        ReservaSemana enVerificacion = a.reservas().get(2);
        assertThat(domingoEfectivo.cliente()).isEqualTo("Ana Pérez");
        assertThat(domingoEfectivo.telefono()).isEqualTo("0991234567");
        // RN-09: faltan 2 horas, menos que el plazo de 3.
        assertThat(hoyALas12.cancelable()).isFalse();
        assertThat(domingoEfectivo.cancelable()).isTrue();
        assertThat(domingoEfectivo.tieneComprobante()).isFalse();
        // RN-11: en verificación no se cancela, pero su comprobante se puede abrir.
        assertThat(enVerificacion.cancelable()).isFalse();
        assertThat(enVerificacion.tieneComprobante()).isTrue();
    }

    @Test
    @DisplayName("dada una cancha inactiva, cuando no tiene reservas en la semana, entonces no sale; si tiene, sí")
    void canchasVisibles() {
        assertThat(semana.ejecutar(null).canchas()).extracting(Cancha::getNombre).containsExactly("Cancha 1", "Cancha 2");

        when(reservas.buscarPorEstadosEntre(any(), eq(LUNES), eq(DOMINGO)))
                .thenReturn(List.of(reserva(1, 3, DOMINGO, 18, MetodoPago.EFECTIVO, EstadoReserva.CONFIRMADA)));
        assertThat(semana.ejecutar(null).canchas()).extracting(Cancha::getNombre).contains("Cancha 3");
    }

    @Test
    @DisplayName("dados bloqueos de esta semana y de la siguiente, cuando se pide, entonces solo trae los de esta semana")
    void bloqueosDeLaSemana() {
        when(bloqueos.findDesde(LUNES)).thenReturn(List.of(
                new Bloqueo(1L, null, DOMINGO, new HoraDelDia(600), new HoraDelDia(720), "Mantenimiento", AHORA),
                new Bloqueo(2L, 1L, DOMINGO.plusDays(1), new HoraDelDia(600), new HoraDelDia(720), "Torneo", AHORA)));

        assertThat(semana.ejecutar(null).bloqueos()).extracting(Bloqueo::id).containsExactly(1L);
    }
}
