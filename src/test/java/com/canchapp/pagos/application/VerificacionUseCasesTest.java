package com.canchapp.pagos.application;

import com.canchapp.pagos.domain.RevisionesComprobante;
import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.pagos.application.ListarComprobantesPendientesUseCase.ComprobantePendiente;
import com.canchapp.pagos.domain.Comprobante;
import com.canchapp.pagos.domain.ComprobanteRepository;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaModificadaException;
import com.canchapp.reservas.domain.ReservaNoEncontradaException;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.reservas.domain.SaldoDeReservas;
import com.canchapp.shared.TransaccionesDirectas;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Pagos · verificación de comprobantes (RF-09)")
class VerificacionUseCasesTest {

    private static final Instant AHORA = Instant.parse("2026-11-28T15:20:00Z");
    private static final LocalDate DOMINGO = LocalDate.of(2026, 11, 29);

    private ReservaRepository reservas;
    private ComprobanteRepository comprobantes;
    private UsuarioRepository usuarios;
    private CanchaRepository canchas;
    private Notificador notificador;
    private SaldoDeReservas saldo;
    private RevisionesComprobante revisiones;
    private VerificarComprobanteUseCase verificar;

    @BeforeEach
    void preparar() {
        reservas = mock(ReservaRepository.class);
        comprobantes = mock(ComprobanteRepository.class);
        usuarios = mock(UsuarioRepository.class);
        canchas = mock(CanchaRepository.class);
        notificador = mock(Notificador.class);
        when(reservas.guardar(any())).thenAnswer(inv -> inv.getArgument(0));
        Cancha cancha = Cancha.reconstituir(1L, "Cancha 1", "Sintético", 30, 50, null, true, AHORA, AHORA);
        when(canchas.findById(1L)).thenReturn(Optional.of(cancha));
        when(canchas.findAll()).thenReturn(List.of(cancha));
        saldo = mock(SaldoDeReservas.class);
        revisiones = mock(RevisionesComprobante.class);
        verificar = new VerificarComprobanteUseCase(reservas, canchas, notificador, saldo, revisiones, new TransaccionesDirectas(),
                Clock.fixed(AHORA, ZoneId.of("America/Guayaquil")));
    }

    private static Reserva enVerificacion(Long id) {
        return Reserva.reconstituir(id, 7L, 1L, DOMINGO, 18 * 60, 19 * 60, MetodoPago.TRANSFERENCIA,
                new BigDecimal("25.00"), EstadoReserva.EN_VERIFICACION, AHORA, AHORA, null);
    }

    private Aviso avisoEnviado() {
        ArgumentCaptor<Aviso> aviso = ArgumentCaptor.forClass(Aviso.class);
        verify(notificador).notificar(aviso.capture());
        return aviso.getValue();
    }

    @Test
    @DisplayName("dado un comprobante en verificación, cuando el administrador lo aprueba, entonces la reserva queda PAGADA y se avisa al cliente")
    void aprobar() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(enVerificacion(9L)));

        assertThat(verificar.aprobar(9L).getEstado()).isEqualTo(EstadoReserva.PAGADA);

        Aviso aviso = avisoEnviado();
        assertThat(aviso.usuarioId()).isEqualTo(7L);
        assertThat(aviso.reservaId()).isEqualTo(9L);
        assertThat(aviso.tipo()).isEqualTo(TipoAviso.PAGO_APROBADO);
        assertThat(aviso.mensaje()).isEqualTo(
                "Tu pago de $25.00 para Cancha 1 el domingo 29 de noviembre de 18:00 a 19:00 fue aprobado. ¡Te esperamos!");
    }

    @Test
    @DisplayName("dado un comprobante en verificación, cuando se rechaza con motivo, entonces la reserva queda RECHAZADA, libera el horario y el aviso lleva el motivo (RN-06)")
    void rechazar() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(enVerificacion(9L)));

        Reserva rechazada = verificar.rechazar(9L, "El monto no coincide");

        assertThat(rechazada.getEstado()).isEqualTo(EstadoReserva.RECHAZADA);
        assertThat(rechazada.bloqueaHorario()).isFalse();
        Aviso aviso = avisoEnviado();
        assertThat(aviso.tipo()).isEqualTo(TipoAviso.COMPROBANTE_RECHAZADO);
        // El saldo que haya usado vuelve al cliente (RF-11).
        verify(saldo).devolverUsado(eq(rechazada), any());
        assertThat(aviso.mensaje()).contains("fue rechazado: El monto no coincide.");
    }

    @Test
    @DisplayName("dado un rechazo sin motivo, cuando se envía, entonces se pide el motivo y no se avisa a nadie (RN-06)")
    void rechazarSinMotivo() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(enVerificacion(9L)));

        assertThatThrownBy(() -> verificar.rechazar(9L, "  ")).hasMessage("Escribe el motivo del rechazo.");
        verifyNoInteractions(notificador);
    }

    @Test
    @DisplayName("dada una reserva que ya fue aprobada, cuando se intenta aprobar otra vez, entonces no se puede")
    void yaRevisada() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(enVerificacion(9L).aprobarComprobante()));

        assertThatThrownBy(() -> verificar.aprobar(9L))
                .isInstanceOf(ReservaInvalidaException.class)
                .hasFieldOrPropertyWithValue("codigo", "TRANSICION_INVALIDA")
                .hasMessage("Este comprobante ya fue verificado.");
        verifyNoInteractions(notificador);
    }

    @Test
    @DisplayName("dada una reserva ya rechazada desde la app, cuando otro administrador la rechaza en el panel, entonces se avisa que ya fue verificado (RF-20)")
    void yaRechazada() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(enVerificacion(9L).rechazarComprobante("No llegó")));

        assertThatThrownBy(() -> verificar.rechazar(9L, "Monto incorrecto"))
                .isInstanceOf(ReservaInvalidaException.class)
                .hasFieldOrPropertyWithValue("codigo", "TRANSICION_INVALIDA")
                .hasMessage("Este comprobante ya fue verificado.");
        verifyNoInteractions(notificador);
    }

    @Test
    @DisplayName("dado que otro administrador la cambió un instante antes, cuando se guarda, entonces no se aplica ni se avisa")
    void otroAdministrador() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(enVerificacion(9L)));
        doThrow(new ReservaModificadaException()).when(reservas).guardar(any());

        assertThatThrownBy(() -> verificar.rechazar(9L, "No llegó la transferencia"))
                .isInstanceOf(ReservaModificadaException.class);
        verifyNoInteractions(notificador);
    }

    @Test
    @DisplayName("dada una reserva que no existe, cuando se aprueba, entonces no se encuentra")
    void noExiste() {
        when(reservas.buscar(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> verificar.aprobar(99L)).isInstanceOf(ReservaNoEncontradaException.class);
    }

    @Test
    @DisplayName("dados dos comprobantes, cuando se listan, entonces sale primero el que espera hace más tiempo, con el cliente y el monto")
    void listaDelMasAntiguo() {
        when(reservas.buscarEnVerificacion()).thenReturn(List.of(enVerificacion(9L), enVerificacion(10L)));
        when(comprobantes.buscarPorReserva(9L)).thenReturn(Optional.of(new Comprobante(1L, 9L, "a.webp", AHORA)));
        when(comprobantes.buscarPorReserva(10L)).thenReturn(Optional.of(
                new Comprobante(2L, 10L, "b.webp", AHORA.minusSeconds(600))));
        when(usuarios.findById(7L)).thenReturn(Optional.empty());

        List<ComprobantePendiente> lista = new ListarComprobantesPendientesUseCase(reservas, comprobantes, usuarios, canchas)
                .ejecutar();

        assertThat(lista).extracting(ComprobantePendiente::reservaId).containsExactly(10L, 9L);
        assertThat(lista.get(0).cancha()).isEqualTo("Cancha 1");
        assertThat(lista.get(0).total()).isEqualTo(new BigDecimal("25.00"));
    }

    @Test
    @DisplayName("dado un administrador, cuando aprueba o rechaza, entonces el comprobante guarda el resultado, cuándo y quién lo revisó (RF-09)")
    void guardaLaRevision() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(enVerificacion(9L)));
        when(reservas.buscar(10L)).thenReturn(Optional.of(enVerificacion(10L)));

        verificar.aprobar(9L, 1L);
        verificar.rechazar(10L, "El monto no coincide", 2L);

        verify(revisiones).registrar(9L, RevisionesComprobante.Resultado.APROBADO, 1L, AHORA);
        verify(revisiones).registrar(10L, RevisionesComprobante.Resultado.RECHAZADO, 2L, AHORA);
    }

    @Test
    @DisplayName("dada una página negativa o un tamaño fuera de 1 a 50, cuando se pide el historial, entonces se rechaza")
    void historialInvalido() {
        ConsultarHistorialComprobantesUseCase historial = new ConsultarHistorialComprobantesUseCase(revisiones);

        assertThatThrownBy(() -> historial.ejecutar(null, -1, 20)).isInstanceOf(ReservaInvalidaException.class);
        assertThatThrownBy(() -> historial.ejecutar(null, 0, 51)).isInstanceOf(ReservaInvalidaException.class);
        historial.ejecutar(null, 0, 20);
        verify(revisiones).historial(RevisionesComprobante.Filtro.TODOS, 0, 20);
    }
}
