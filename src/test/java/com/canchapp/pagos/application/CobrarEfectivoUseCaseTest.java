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
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Pagos · cobro en efectivo en el complejo (RF-10)")
class CobrarEfectivoUseCaseTest {

    private ReservaRepository reservas;
    private CobrarEfectivoUseCase cobrar;

    @BeforeEach
    void preparar() {
        reservas = mock(ReservaRepository.class);
        when(reservas.guardar(any())).thenAnswer(inv -> inv.getArgument(0));
        cobrar = new CobrarEfectivoUseCase(reservas);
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
