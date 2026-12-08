package com.canchapp.pagos.application;

import com.canchapp.configuracion.domain.Complejo;
import com.canchapp.configuracion.domain.ConfiguracionComplejo;
import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.configuracion.domain.PoliticaReserva;
import com.canchapp.configuracion.domain.TipoCuenta;
import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.pagos.application.CancelarReservaUseCase.Cancelacion;
import com.canchapp.pagos.domain.SaldoRepository;
import com.canchapp.pagos.domain.TipoMovimientoSaldo;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaEnVerificacionException;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaNoEncontradaException;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.shared.domain.Transacciones;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Pagos · cancelación de reservas (RF-12)")
class CancelarReservaUseCaseTest {

    /** Sábado 28/11/2026 a las 10:00 en Calceta. */
    private static final Instant AHORA = Instant.parse("2026-11-28T15:00:00Z");
    private static final LocalDate HOY = LocalDate.of(2026, 11, 28);
    private static final Long CLIENTE = 7L;

    private ReservaRepository reservas;
    private SaldoRepository saldos;
    private UsuarioRepository usuarios;
    private Notificador notificador;
    private int transaccionesAbiertas;
    private CancelarReservaUseCase cancelar;

    @BeforeEach
    void preparar() {
        reservas = mock(ReservaRepository.class);
        saldos = mock(SaldoRepository.class);
        usuarios = mock(UsuarioRepository.class);
        notificador = mock(Notificador.class);
        ConfiguracionRepository configuracion = mock(ConfiguracionRepository.class);
        when(configuracion.obtener()).thenReturn(new ConfiguracionComplejo(
                new Complejo("Complejo Deportivo Calceta", "Calceta", "0969908865", "Banco Pichincha", TipoCuenta.AHORROS,
                        "2201234567", "Complejo Deportivo Calceta"),
                new PoliticaReserva(15, 3, 1, 3, true), AHORA));
        when(reservas.guardar(any())).thenAnswer(inv -> inv.getArgument(0));
        when(saldos.acreditar(any(), any(), any(), any(), any())).thenReturn(new BigDecimal("25.00"));
        Transacciones transacciones = new Transacciones() {
            @Override
            public <T> T enTransaccion(Supplier<T> bloque) {
                transaccionesAbiertas++;
                return bloque.get();
            }
        };
        cancelar = new CancelarReservaUseCase(reservas, saldos, configuracion, usuarios, notificador, transacciones,
                Clock.fixed(AHORA, ZoneId.of("America/Guayaquil")));
    }

    /** Reserva 9 del cliente 7, de hoy a la hora indicada. */
    private static Reserva reserva(EstadoReserva estado, int horaInicio) {
        return Reserva.reconstituir(9L, CLIENTE, 1L, HOY, horaInicio * 60, horaInicio * 60 + 60, MetodoPago.TRANSFERENCIA,
                new BigDecimal("25.00"), estado, AHORA, null, null);
    }

    @Test
    @DisplayName("dada una reserva pagada a las 18:00, cuando el cliente cancela a las 10:00, entonces queda CANCELADA y el total pasa a saldo a favor (RN-09)")
    void pagadaPasaASaldo() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(reserva(EstadoReserva.PAGADA, 18)));

        Cancelacion c = cancelar.ejecutar(9L, CLIENTE);

        assertThat(c.reserva().getEstado()).isEqualTo(EstadoReserva.CANCELADA);
        assertThat(c.reserva().bloqueaHorario()).isFalse();
        assertThat(c.saldoAcreditado()).isEqualTo(new BigDecimal("25.00"));
        verify(saldos).acreditar(CLIENTE, 9L, TipoMovimientoSaldo.CANCELACION, new BigDecimal("25.00"), AHORA);
        assertThat(transaccionesAbiertas).isEqualTo(1);
        // RF-16: al cliente, el saldo agregado; a los administradores, que el horario quedó libre.
        verify(notificador).notificar(argThat(a -> a.usuarioId().equals(CLIENTE) && a.tipo() == TipoAviso.SALDO_AGREGADO
                && a.mensaje().contains("$25.00")));
        verify(notificador).notificarAdministradores(eq(9L), eq(TipoAviso.RESERVA_CANCELADA), any(), any(), eq(AHORA));
    }

    @Test
    @DisplayName("dada una reserva pendiente de comprobante, cuando se cancela, entonces se cancela sin acreditar nada: no se pagó")
    void pendienteNoAcredita() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(reserva(EstadoReserva.PENDIENTE_COMPROBANTE, 18)));

        Cancelacion c = cancelar.ejecutar(9L, CLIENTE);

        assertThat(c.reserva().getEstado()).isEqualTo(EstadoReserva.CANCELADA);
        assertThat(c.saldoAcreditado()).isZero();
        verify(saldos, never()).acreditar(any(), any(), any(), any(), any());
        verify(notificador, never()).notificar(any());
        verify(notificador).notificarAdministradores(eq(9L), eq(TipoAviso.RESERVA_CANCELADA), any(), any(), eq(AHORA));
    }

    @Test
    @DisplayName("dada una reserva a las 12:00, cuando se cancela a las 10:00, entonces está fuera del plazo de 3 horas (RN-09)")
    void fueraDePlazo() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(reserva(EstadoReserva.PAGADA, 12)));

        assertThatThrownBy(() -> cancelar.ejecutar(9L, CLIENTE))
                .isInstanceOf(ReservaInvalidaException.class)
                .hasFieldOrPropertyWithValue("codigo", "FUERA_DE_PLAZO");
        verify(reservas, never()).guardar(any());
        verifyNoInteractions(saldos);
    }

    @Test
    @DisplayName("dada una reserva en verificación, cuando el cliente intenta cancelar, entonces no se cancela, se marca y se avisa a cada administrador (RN-11)")
    void enVerificacionAlerta() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(reserva(EstadoReserva.EN_VERIFICACION, 18)));
        Usuario admin1 = mock(Usuario.class);
        Usuario admin2 = mock(Usuario.class);
        when(admin1.getId()).thenReturn(1L);
        when(admin2.getId()).thenReturn(2L);
        when(usuarios.findAdministradoresActivos()).thenReturn(List.of(admin1, admin2));

        assertThatThrownBy(() -> cancelar.ejecutar(9L, CLIENTE)).isInstanceOf(ReservaEnVerificacionException.class);

        ArgumentCaptor<Reserva> guardada = ArgumentCaptor.forClass(Reserva.class);
        verify(reservas).guardar(guardada.capture());
        assertThat(guardada.getValue().getEstado()).isEqualTo(EstadoReserva.EN_VERIFICACION);
        assertThat(guardada.getValue().isCancelacionSolicitada()).isTrue();
        ArgumentCaptor<Aviso> avisos = ArgumentCaptor.forClass(Aviso.class);
        verify(notificador, times(2)).notificar(avisos.capture());
        assertThat(avisos.getAllValues()).extracting(Aviso::usuarioId).containsExactly(1L, 2L);
        assertThat(avisos.getAllValues()).allSatisfy(a -> assertThat(a.tipo()).isEqualTo(TipoAviso.ALERTA_CANCELACION));
        verifyNoInteractions(saldos);
    }

    @Test
    @DisplayName("dada una reserva en verificación ya marcada, cuando el cliente insiste, entonces no se repite la alerta")
    void alertaUnaSolaVez() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(reserva(EstadoReserva.EN_VERIFICACION, 18).solicitarCancelacion()));

        assertThatThrownBy(() -> cancelar.ejecutar(9L, CLIENTE)).isInstanceOf(ReservaEnVerificacionException.class);

        verify(reservas, never()).guardar(any());
        verifyNoInteractions(notificador);
    }

    @Test
    @DisplayName("dada la reserva de otro cliente, cuando intenta cancelarla, entonces no la encuentra")
    void otroCliente() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(reserva(EstadoReserva.PAGADA, 18)));

        assertThatThrownBy(() -> cancelar.ejecutar(9L, 8L)).isInstanceOf(ReservaNoEncontradaException.class);
        verify(reservas, never()).guardar(any());
    }

    @Test
    @DisplayName("dada una reserva ya cancelada, cuando se cancela otra vez, entonces no se puede ni se acredita dos veces")
    void yaCancelada() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(reserva(EstadoReserva.CANCELADA, 18)));

        assertThatThrownBy(() -> cancelar.ejecutar(9L, CLIENTE))
                .hasFieldOrPropertyWithValue("codigo", "TRANSICION_INVALIDA");
        verify(saldos, never()).acreditar(any(), eq(9L), any(), any(), any());
    }

    @Test
    @DisplayName("dada una reserva pagada a las 18:00, cuando el administrador la cancela desde el panel, entonces el total pasa al saldo del cliente y se le avisa (RF-19)")
    void administradorCancela() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(reserva(EstadoReserva.PAGADA, 18)));

        Cancelacion c = cancelar.ejecutarComoAdministrador(9L);

        assertThat(c.reserva().getEstado()).isEqualTo(EstadoReserva.CANCELADA);
        verify(saldos).acreditar(CLIENTE, 9L, TipoMovimientoSaldo.CANCELACION, new BigDecimal("25.00"), AHORA);
        verify(notificador).notificar(argThat(a -> a.usuarioId().equals(CLIENTE) && a.tipo() == TipoAviso.RESERVA_CANCELADA
                && a.mensaje().startsWith("El complejo canceló tu reserva") && a.mensaje().contains("$25.00")));
        verify(notificador, never()).notificarAdministradores(any(), any(), any(), any(), any());
        assertThat(transaccionesAbiertas).isEqualTo(1);
    }

    @Test
    @DisplayName("dada una reserva en verificación, cuando el administrador la cancela, entonces le pide verificar el comprobante primero y no alerta (RN-11)")
    void administradorEnVerificacion() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(reserva(EstadoReserva.EN_VERIFICACION, 18)));

        assertThatThrownBy(() -> cancelar.ejecutarComoAdministrador(9L))
                .isInstanceOf(ReservaEnVerificacionException.class)
                .hasMessageContaining("Apruébalo o recházalo");
        verify(reservas, never()).guardar(any());
        verifyNoInteractions(notificador);
    }

    @Test
    @DisplayName("dada una reserva a las 12:00, cuando el administrador la cancela a las 10:00, entonces aplica el mismo plazo que el cliente (RN-09)")
    void administradorFueraDePlazo() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(reserva(EstadoReserva.CONFIRMADA, 12)));

        assertThatThrownBy(() -> cancelar.ejecutarComoAdministrador(9L))
                .isInstanceOf(ReservaInvalidaException.class)
                .hasFieldOrPropertyWithValue("codigo", "FUERA_DE_PLAZO");
    }
}
