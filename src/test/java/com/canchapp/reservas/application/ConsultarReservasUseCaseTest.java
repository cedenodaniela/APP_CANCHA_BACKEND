package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.configuracion.domain.Complejo;
import com.canchapp.configuracion.domain.ConfiguracionComplejo;
import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.configuracion.domain.PoliticaReserva;
import com.canchapp.configuracion.domain.TipoCuenta;
import com.canchapp.reservas.application.ConsultarReservasUseCase.ReservaDetalle;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.PaginaReservas;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaNoEncontradaException;
import com.canchapp.reservas.domain.ReservaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Reservas · consultar para pagar (RF-08)")
class ConsultarReservasUseCaseTest {

    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");
    private static final Instant CREADA = Instant.parse("2026-11-28T15:00:00Z");
    private static final Long CLIENTE = 7L;

    private ReservaRepository reservas;
    private CanchaRepository canchas;
    private ConfiguracionRepository configuracion;

    @BeforeEach
    void preparar() {
        reservas = mock(ReservaRepository.class);
        canchas = mock(CanchaRepository.class);
        configuracion = mock(ConfiguracionRepository.class);
        when(reservas.guardar(any())).thenAnswer(inv -> inv.getArgument(0));
        when(canchas.findById(1L)).thenReturn(Optional.of(
                Cancha.reconstituir(1L, "Cancha 1", "Sintético", 30, 50, null, true, CREADA, CREADA)));
        when(configuracion.obtener()).thenReturn(new ConfiguracionComplejo(
                new Complejo("Complejo Deportivo Calceta", "Calceta", "0969908865", "Banco Pichincha", TipoCuenta.AHORROS,
                        "2201234567", "Complejo Deportivo Calceta"),
                new PoliticaReserva(15, 3, 1, 3, true), CREADA));
    }

    private ConsultarReservasUseCase a(Instant ahora) {
        return new ConsultarReservasUseCase(reservas, canchas, configuracion, Clock.fixed(ahora, ZONA));
    }

    private static Reserva pendiente(Long id, Instant creada) {
        Reserva n = Reserva.nueva(CLIENTE, 1L, LocalDate.of(2026, 11, 29), 18 * 60, 19 * 60, MetodoPago.TRANSFERENCIA,
                new BigDecimal("25.00"), creada, 15);
        return Reserva.reconstituir(id, n.getClienteId(), n.getCanchaId(), n.getFecha(), n.getMinutoInicio(),
                n.getMinutoFin(), n.getMetodoPago(), n.getTotal(), n.getEstado(), n.getCreadaEn(),
                n.getVenceComprobanteEn(), null);
    }

    @Test
    @DisplayName("dada su reserva, cuando el cliente la consulta, entonces recibe la cancha y los datos bancarios del complejo (RF-03)")
    void detalleDelDueno() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(pendiente(9L, CREADA)));

        ReservaDetalle d = a(CREADA.plus(Duration.ofMinutes(5))).detalle(9L, CLIENTE, false);

        assertThat(d.cancha()).isEqualTo("Cancha 1");
        assertThat(d.complejo().numeroCuenta()).isEqualTo("2201234567");
        assertThat(d.reserva().getEstado()).isEqualTo(EstadoReserva.PENDIENTE_COMPROBANTE);
        // Mañana a las 18:00: se puede cancelar hasta las 15:00 y, como no se pagó, no vuelve nada (RF-12).
        assertThat(d.cancelable()).isTrue();
        assertThat(d.cancelableHasta()).isEqualTo(Instant.parse("2026-11-29T20:00:00Z"));
        assertThat(d.saldoAlCancelar()).isZero();
        verify(reservas, never()).guardar(any());
    }

    @Test
    @DisplayName("dada la reserva de otro cliente, cuando la consulta, entonces no la encuentra; el administrador sí (RNF-03)")
    void detalleDeOtro() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(pendiente(9L, CREADA)));

        assertThatThrownBy(() -> a(CREADA).detalle(9L, 8L, false)).isInstanceOf(ReservaNoEncontradaException.class);
        assertThat(a(CREADA).detalle(9L, 1L, true).reserva().getId()).isEqualTo(9L);
    }

    @Test
    @DisplayName("dada una reserva cuyo plazo pasó, cuando se consulta, entonces se expira y se guarda antes de mostrarla (RN-05)")
    void expiraAlConsultar() {
        when(reservas.buscar(9L)).thenReturn(Optional.of(pendiente(9L, CREADA)));

        ReservaDetalle d = a(CREADA.plus(Duration.ofMinutes(16))).detalle(9L, CLIENTE, false);

        assertThat(d.reserva().getEstado()).isEqualTo(EstadoReserva.EXPIRADA);
        verify(reservas).guardar(any());
    }

    @Test
    @DisplayName("dadas una reserva vigente y otra vencida, cuando se piden las reservas en curso, entonces solo sale la vigente")
    void enCurso() {
        Instant ahora = CREADA.plus(Duration.ofMinutes(20));
        when(reservas.buscarPendientesDeComprobante(CLIENTE)).thenReturn(List.of(
                pendiente(9L, CREADA), pendiente(10L, CREADA.plus(Duration.ofMinutes(10)))));

        List<ReservaDetalle> enCurso = a(ahora).enCurso(CLIENTE);

        assertThat(enCurso).extracting(d -> d.reserva().getId()).containsExactly(10L);
    }

    @Test
    @DisplayName("dadas sus reservas vigentes, cuando el cliente pide las próximas, entonces salen las vigentes y la que acaba de vencer pasa al historial (RF-14)")
    void proximas() {
        Instant ahora = CREADA.plus(Duration.ofMinutes(20));
        Reserva vencida = pendiente(9L, CREADA);
        Reserva vigente = pendiente(10L, CREADA.plus(Duration.ofMinutes(10)));
        when(reservas.buscarDeCliente(eq(CLIENTE), any())).thenReturn(List.of(vencida, vigente));

        List<ReservaDetalle> proximas = a(ahora).proximas(CLIENTE);

        assertThat(proximas).extracting(d -> d.reserva().getId()).containsExactly(10L);
        verify(reservas).guardar(any());
    }

    @Test
    @DisplayName("dado su historial, cuando el cliente pide una página, entonces recibe esa página con sus datos y si hay más (RF-14)")
    void historial() {
        Reserva expirada = pendiente(9L, CREADA).expirar(CREADA.plus(Duration.ofMinutes(15)));
        when(reservas.buscarPaginaDeCliente(eq(CLIENTE), eq(EstadoReserva.cerrados()), eq(1),
                eq(ConsultarReservasUseCase.TAMANO_PAGINA))).thenReturn(new PaginaReservas(List.of(expirada), 1, true));

        ConsultarReservasUseCase.PaginaDetalles pagina = a(CREADA).historial(CLIENTE, 1);

        assertThat(pagina.pagina()).isEqualTo(1);
        assertThat(pagina.hayMas()).isTrue();
        assertThat(pagina.reservas()).singleElement().satisfies(d -> assertThat(d.cancha()).isEqualTo("Cancha 1"));
    }

    @Test
    @DisplayName("dada una página negativa, cuando se pide el historial, entonces se rechaza")
    void paginaNegativa() {
        assertThatThrownBy(() -> a(CREADA).historial(CLIENTE, -1)).isInstanceOf(ReservaInvalidaException.class);
    }

    @Test
    @DisplayName("dados los estados, cuando se separan, entonces las vigentes y las cerradas no se repiten ni falta ninguna")
    void estadosSeparados() {
        assertThat(EstadoReserva.cerrados()).doesNotContainAnyElementsOf(EstadoReserva.activos());
        assertThat(EstadoReserva.cerrados().size() + EstadoReserva.activos().size()).isEqualTo(EstadoReserva.values().length);
    }
}
