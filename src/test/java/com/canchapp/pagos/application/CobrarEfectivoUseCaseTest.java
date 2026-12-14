package com.canchapp.pagos.application;

import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaNoEncontradaException;
import com.canchapp.reservas.domain.ReservaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Pagos · cobro en efectivo en el complejo (RF-10)")
class CobrarEfectivoUseCaseTest {

    /** Sábado 28/11/2026 a las 18:30 en Calceta: el partido de 18:00 a 19:00 ya empezó. */
    private static final Instant EN_EL_PARTIDO = Instant.parse("2026-11-28T23:30:00Z");

    private ReservaRepository reservas;
    private CobrarEfectivoUseCase cobrar;

    @BeforeEach
    void preparar() {
        reservas = mock(ReservaRepository.class);
        when(reservas.guardar(any())).thenAnswer(inv -> inv.getArgument(0));
        cobrar = new CobrarEfectivoUseCase(reservas, Clock.fixed(EN_EL_PARTIDO, ZoneId.of("America/Guayaquil")));
    }

    private static Reserva con(EstadoReserva estado, MetodoPago metodo) {
        return Reserva.reconstituir(9L, 7L, 1L, LocalDate.of(2026, 11, 28), 18 * 60, 19 * 60, metodo,
                new BigDecimal("25.00"), estado, Instant.now(), null, null);
    }

    @Test
    @DisplayName("dada una reserva confirmada en efectivo, cuando el administrador registra el pago, entonces queda PAGADA")
    void registraElPago() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(con(EstadoReserva.CONFIRMADA, MetodoPago.EFECTIVO)));

        assertThat(cobrar.registrarPago(9L).getEstado()).isEqualTo(EstadoReserva.PAGADA);
    }

    @Test
    @DisplayName("dada una reserva confirmada en efectivo, cuando el cliente no llega, entonces queda NO_ASISTIO (RN-08)")
    void marcaLaInasistencia() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(con(EstadoReserva.CONFIRMADA, MetodoPago.EFECTIVO)));

        assertThat(cobrar.marcarInasistencia(9L).getEstado()).isEqualTo(EstadoReserva.NO_ASISTIO);
    }

    @Test
    @DisplayName("dada una reserva en efectivo que todavía no empieza, cuando se marca «No asistió», entonces se rechaza con PARTIDO_NO_INICIA")
    void inasistenciaAntesDelInicio() {
        Reserva manana = Reserva.reconstituir(9L, 7L, 1L, LocalDate.of(2026, 11, 29), 18 * 60, 19 * 60,
                MetodoPago.EFECTIVO, new BigDecimal("25.00"), EstadoReserva.CONFIRMADA, Instant.now(), null, null);
        when(reservas.buscar(9L)).thenReturn(Optional.of(manana));

        assertThatThrownBy(() -> cobrar.marcarInasistencia(9L))
                .isInstanceOf(ReservaInvalidaException.class)
                .hasFieldOrPropertyWithValue("codigo", "PARTIDO_NO_INICIA");
    }

    @Test
    @DisplayName("dada una reserva por cerrar, cuando el administrador registra el pago, entonces queda COMPLETADA")
    void pagoDeUnaPorCerrar() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(con(EstadoReserva.POR_CERRAR, MetodoPago.EFECTIVO)));

        assertThat(cobrar.registrarPago(9L).getEstado()).isEqualTo(EstadoReserva.COMPLETADA);
    }

    @Test
    @DisplayName("dada una reserva por cerrar, cuando el administrador marca «No asistió», entonces queda NO_ASISTIO (RN-08)")
    void inasistenciaDeUnaPorCerrar() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(con(EstadoReserva.POR_CERRAR, MetodoPago.EFECTIVO)));

        assertThat(cobrar.marcarInasistencia(9L).getEstado()).isEqualTo(EstadoReserva.NO_ASISTIO);
    }

    @Test
    @DisplayName("dada una reserva por transferencia, cuando se intenta cobrar en efectivo, entonces no se puede")
    void soloConfirmadas() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(con(EstadoReserva.EN_VERIFICACION, MetodoPago.TRANSFERENCIA)));

        assertThatThrownBy(() -> cobrar.registrarPago(9L))
                .isInstanceOf(ReservaInvalidaException.class)
                .hasFieldOrPropertyWithValue("codigo", "TRANSICION_INVALIDA");
        assertThatThrownBy(() -> cobrar.marcarInasistencia(9L)).isInstanceOf(ReservaInvalidaException.class);
    }

    @Test
    @DisplayName("dada una reserva que no existe, cuando se cobra, entonces no se encuentra")
    void noExiste() {
        when(reservas.buscar(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cobrar.registrarPago(99L)).isInstanceOf(ReservaNoEncontradaException.class);
    }
}
