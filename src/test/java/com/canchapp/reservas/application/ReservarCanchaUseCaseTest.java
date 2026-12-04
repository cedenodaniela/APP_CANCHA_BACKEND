package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.configuracion.domain.Complejo;
import com.canchapp.configuracion.domain.ConfiguracionComplejo;
import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.configuracion.domain.PoliticaReserva;
import com.canchapp.configuracion.domain.TipoCuenta;
import com.canchapp.horarios.domain.BloqueoRepository;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.horarios.domain.HorarioDia;
import com.canchapp.horarios.domain.HorarioInvalidoException;
import com.canchapp.horarios.domain.HorarioRepository;
import com.canchapp.horarios.domain.HorarioSemanal;
import com.canchapp.horarios.domain.Tarifa;
import com.canchapp.horarios.domain.TarifaRepository;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.reservas.application.ReservarCanchaUseCase.Cotizacion;
import com.canchapp.reservas.application.ReservarCanchaUseCase.OpcionPago;
import com.canchapp.reservas.application.ReservarCanchaUseCase.ReservaCreada;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.HorarioOcupadoException;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.reservas.domain.SaldoDeReservas;
import com.canchapp.shared.TransaccionesDirectas;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Reservas · reserva con bloqueo de horario (RF-07)")
class ReservarCanchaUseCaseTest {

    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");
    /** 28/11/2026 a las 10:00 en Calceta. */
    private static final Instant AHORA = Instant.parse("2026-11-28T15:00:00Z");
    private static final LocalDate HOY = LocalDate.of(2026, 11, 28);
    private static final Long CLIENTE = 7L;

    private ReservaRepository reservas;
    private SaldoDeReservas saldo;
    private Notificador notificador;
    private ReservarCanchaUseCase caso;

    @BeforeEach
    void preparar() {
        HorarioRepository horarios = mock(HorarioRepository.class);
        TarifaRepository tarifas = mock(TarifaRepository.class);
        BloqueoRepository bloqueos = mock(BloqueoRepository.class);
        CanchaRepository canchas = mock(CanchaRepository.class);
        ConfiguracionRepository configuracion = mock(ConfiguracionRepository.class);
        reservas = mock(ReservaRepository.class);

        when(configuracion.obtener()).thenReturn(new ConfiguracionComplejo(
                new Complejo("Complejo Deportivo Calceta", "Calceta", "0969908865", "Banco Pichincha", TipoCuenta.AHORROS,
                        "2201234567", "Complejo Deportivo Calceta"),
                new PoliticaReserva(15, 3, 1, 3, true), AHORA));
        when(horarios.obtener()).thenReturn(HorarioSemanal.de(Arrays.stream(DayOfWeek.values())
                .map(d -> new HorarioDia(d, true, hora("10:00"), hora("24:00"))).toList()));
        when(tarifas.findAll()).thenReturn(List.of(
                Tarifa.de(1L, EnumSet.allOf(DayOfWeek.class), hora("10:00"), hora("18:00"), new BigDecimal("20")),
                Tarifa.de(2L, EnumSet.allOf(DayOfWeek.class), hora("18:00"), hora("24:00"), new BigDecimal("25"))));
        when(bloqueos.findDesde(any())).thenReturn(List.of());
        when(canchas.findById(1L)).thenReturn(Optional.of(
                Cancha.reconstituir(1L, "Cancha 1", "Sintético", 30, 50, null, true, AHORA, AHORA)));
        when(reservas.minutosOcupados(any(), any())).thenReturn(Set.of());
        when(reservas.guardar(any())).thenAnswer(inv -> {
            Reserva r = inv.getArgument(0);
            return Reserva.reconstituir(99L, r.getClienteId(), r.getCanchaId(), r.getFecha(), r.getMinutoInicio(),
                    r.getMinutoFin(), r.getMetodoPago(), r.getTotal(), r.getEstado(), r.getCreadaEn(),
                    r.getVenceComprobanteEn(), r.getMotivoRechazo(), 0L, false, r.getSaldoAplicado());
        });

        Clock reloj = Clock.fixed(AHORA, ZONA);
        ConsultarDisponibilidadUseCase disponibilidad = new ConsultarDisponibilidadUseCase(horarios, tarifas, bloqueos,
                reservas, canchas, configuracion, reloj);
        saldo = mock(SaldoDeReservas.class);
        notificador = mock(Notificador.class);
        when(saldo.disponible(any())).thenReturn(new BigDecimal("0.00"));
        caso = new ReservarCanchaUseCase(disponibilidad, reservas, configuracion, saldo, notificador,
                new TransaccionesDirectas(), reloj);
    }

    @Test
    @DisplayName("dadas las 17:00 y las 18:00, cuando se cotiza, entonces cada hora cobra su franja y se suman: $20 + $25 = $45 (RN-03)")
    void cotizaPorFranja() {
        Cotizacion c = caso.cotizar(1L, HOY, List.of("17:00", "18:00"));

        assertThat(c.total()).isEqualTo(new BigDecimal("45.00"));
        assertThat(c.minutoInicio()).isEqualTo(17 * 60);
        assertThat(c.minutoFin()).isEqualTo(19 * 60);
        assertThat(c.cancha()).isEqualTo("Cancha 1");
        assertThat(c.minutosParaComprobante()).isEqualTo(15);
        verify(reservas, never()).guardar(any());
    }

    @Test
    @DisplayName("dados bloques libres, cuando se reserva, entonces queda PENDIENTE_COMPROBANTE por transferencia con 15 minutos para el comprobante (RN-05)")
    void reservaPorTransferencia() {
        ReservaCreada creada = caso.reservar(CLIENTE, 1L, HOY, List.of("18:00", "17:00"));

        Reserva r = creada.reserva();
        assertThat(r.getId()).isEqualTo(99L);
        assertThat(r.getClienteId()).isEqualTo(CLIENTE);
        assertThat(r.getEstado()).isEqualTo(EstadoReserva.PENDIENTE_COMPROBANTE);
        assertThat(r.getMetodoPago()).isEqualTo(MetodoPago.TRANSFERENCIA);
        assertThat(r.getTotal()).isEqualTo(new BigDecimal("45.00"));
        assertThat(r.getVenceComprobanteEn()).isEqualTo(AHORA.plus(Duration.ofMinutes(15)));
        assertThat(creada.cancha()).isEqualTo("Cancha 1");
    }

    @Test
    @DisplayName("dado un bloque repetido, cuando se reserva, entonces se cuenta una sola vez")
    void bloqueRepetido() {
        assertThat(caso.cotizar(1L, HOY, List.of("10:00", "11:00", "10:00")).total()).isEqualTo(new BigDecimal("40.00"));
    }

    @Test
    @DisplayName("dada una sola hora, cuando se reserva, entonces se acepta: la reserva mínima es de 1 hora (RN-01)")
    void unSoloBloque() {
        Reserva r = caso.reservar(CLIENTE, 1L, HOY, List.of("18:00")).reserva();

        assertThat(r.getMinutoInicio()).isEqualTo(18 * 60);
        assertThat(r.getMinutoFin()).isEqualTo(19 * 60);
        assertThat(r.getTotal()).isEqualTo(new BigDecimal("25.00"));
    }

    @Test
    @DisplayName("dada una hora que no es en punto, como 17:30, cuando se reserva, entonces se rechaza: los bloques son de 1 hora (RN-01)")
    void horaQueNoEsEnPunto() {
        assertThatThrownBy(() -> caso.reservar(CLIENTE, 1L, HOY, List.of("17:30")))
                .isInstanceOf(HorarioInvalidoException.class)
                .hasMessageContaining("horas en punto");
        verify(reservas, never()).guardar(any());
    }

    @Test
    @DisplayName("dada una lista sin horas, cuando se reserva, entonces se rechaza")
    void sinHoras() {
        assertThatThrownBy(() -> caso.reservar(CLIENTE, 1L, HOY, List.of()))
                .isInstanceOf(ReservaInvalidaException.class);
    }

    @Test
    @DisplayName("dados bloques con un hueco, cuando se reserva, entonces se rechaza: deben ser consecutivos (RN-01)")
    void bloquesConHueco() {
        assertThatThrownBy(() -> caso.reservar(CLIENTE, 1L, HOY, List.of("17:00", "19:00")))
                .isInstanceOf(ReservaInvalidaException.class)
                .hasMessage("Elige bloques seguidos, sin huecos entre ellos.");
    }

    @Test
    @DisplayName("dado un bloque con otra reserva activa, cuando se reserva, entonces recibe HORARIO_OCUPADO (RN-04)")
    void bloqueOcupado() {
        when(reservas.minutosOcupados(1L, HOY)).thenReturn(Set.of(18 * 60));

        assertThatThrownBy(() -> caso.reservar(CLIENTE, 1L, HOY, List.of("17:00", "18:00")))
                .isInstanceOf(HorarioOcupadoException.class);
        verify(reservas, never()).guardar(any());
    }

    @Test
    @DisplayName("dado que otro cliente reservó en el mismo instante, cuando se guarda, entonces recibe HORARIO_OCUPADO (RN-04)")
    void carreraEnLaBaseDeDatos() {
        doThrow(new HorarioOcupadoException()).when(reservas).guardar(any());

        assertThatThrownBy(() -> caso.reservar(CLIENTE, 1L, HOY, List.of("17:00", "18:00")))
                .isInstanceOf(HorarioOcupadoException.class)
                .hasMessage("Este horario ya fue reservado. Elige otro.");
    }

    @Test
    @DisplayName("dado un bloque antes de la apertura, cuando se reserva, entonces se rechaza (RN-02b)")
    void fueraDelHorario() {
        assertThatThrownBy(() -> caso.reservar(CLIENTE, 1L, HOY, List.of("09:00", "10:00")))
                .isInstanceOf(ReservaInvalidaException.class)
                .hasMessage("El bloque de las 09:00 no está disponible para reservar.");
    }

    @Test
    @DisplayName("dada una fecha fuera de la anticipación, cuando se reserva, entonces se rechaza (RN-02)")
    void fueraDeAnticipacion() {
        assertThatThrownBy(() -> caso.reservar(CLIENTE, 1L, HOY.plusDays(4), List.of("17:00", "18:00")))
                .isInstanceOf(ReservaInvalidaException.class);
    }

    @Test
    @DisplayName("dado un bloque mal escrito, cuando se reserva, entonces se rechaza con el formato esperado")
    void bloqueMalEscrito() {
        assertThatThrownBy(() -> caso.reservar(CLIENTE, 1L, HOY, List.of("17:15", "17:45")))
                .isInstanceOf(HorarioInvalidoException.class);
    }

    @Test
    @DisplayName("dada una solicitud sin cancha, sin fecha o sin bloques, cuando se reserva, entonces se pide el dato")
    void faltanDatos() {
        assertThatThrownBy(() -> caso.reservar(CLIENTE, null, HOY, List.of("17:00", "18:00")))
                .hasMessage("Elige la cancha.");
        assertThatThrownBy(() -> caso.reservar(CLIENTE, 1L, null, List.of("17:00", "18:00")))
                .hasMessage("Elige la fecha.");
        assertThatThrownBy(() -> caso.reservar(CLIENTE, 1L, HOY, List.of()))
                .hasMessage("Elige los bloques que quieres reservar.");
    }

    private static HoraDelDia hora(String texto) {
        return HoraDelDia.de(texto, "la hora");
    }

    @Test
    @DisplayName("dado un cliente que puede pagar en efectivo, cuando cotiza, entonces se le ofrecen transferencia y efectivo (RF-10)")
    void cotizaConMetodos() {
        Cotizacion c = caso.cotizar(CLIENTE, 1L, HOY, List.of("17:00", "18:00"));

        assertThat(c.metodosPago()).containsExactly(
                new OpcionPago(MetodoPago.TRANSFERENCIA, true, null),
                new OpcionPago(MetodoPago.EFECTIVO, true, null));
    }

    @Test
    @DisplayName("dado un cliente con una reserva en efectivo por pagar, cuando cotiza, entonces el efectivo sale no disponible con su motivo (RN-07)")
    void efectivoAgotado() {
        when(reservas.contarEfectivoPorPagar(CLIENTE)).thenReturn(1);

        OpcionPago efectivo = caso.cotizar(CLIENTE, 1L, HOY, List.of("17:00", "18:00")).metodosPago().get(1);

        assertThat(efectivo.disponible()).isFalse();
        assertThat(efectivo.motivo()).contains("en efectivo por pagar");
    }

    @Test
    @DisplayName("dado un cliente que puede, cuando reserva en efectivo, entonces queda CONFIRMADA sin plazo de comprobante (RF-10)")
    void reservaEnEfectivo() {
        Reserva r = caso.reservar(CLIENTE, 1L, HOY, List.of("17:00", "18:00"), MetodoPago.EFECTIVO).reserva();

        assertThat(r.getEstado()).isEqualTo(EstadoReserva.CONFIRMADA);
        assertThat(r.getMetodoPago()).isEqualTo(MetodoPago.EFECTIVO);
        assertThat(r.getVenceComprobanteEn()).isNull();
        assertThat(r.getTotal()).isEqualTo(new BigDecimal("45.00"));
    }

    @Test
    @DisplayName("dado un cliente con una inasistencia y la política activa, cuando reserva en efectivo, entonces recibe EFECTIVO_NO_DISPONIBLE (RN-08)")
    void inasistenciaLimita() {
        when(reservas.contarInasistencias(CLIENTE)).thenReturn(1);

        assertThatThrownBy(() -> caso.reservar(CLIENTE, 1L, HOY, List.of("17:00", "18:00"), MetodoPago.EFECTIVO))
                .isInstanceOf(ReservaInvalidaException.class)
                .hasFieldOrPropertyWithValue("codigo", "EFECTIVO_NO_DISPONIBLE");
        verify(reservas, never()).guardar(any());
        // Por transferencia sí puede.
        assertThat(caso.reservar(CLIENTE, 1L, HOY, List.of("17:00", "18:00"), MetodoPago.TRANSFERENCIA).reserva().getEstado())
                .isEqualTo(EstadoReserva.PENDIENTE_COMPROBANTE);
    }

    @Test
    @DisplayName("dado un saldo que no cubre el total, cuando se elige pagar solo con saldo, entonces se pide elegir cómo pagar la diferencia (RF-11)")
    void saldoNoAlcanza() {
        when(saldo.disponible(CLIENTE)).thenReturn(new BigDecimal("5.00"));

        assertThatThrownBy(() -> caso.reservar(CLIENTE, 1L, HOY, List.of("17:00", "18:00"), MetodoPago.SALDO_FAVOR))
                .isInstanceOf(ReservaInvalidaException.class)
                .hasMessageContaining("no alcanza");
    }

    @Test
    @DisplayName("dado un saldo de $10, cuando cotiza 17:00–19:00 ($45), entonces se le ofrece aplicar $10 y pagar $35 (RF-11)")
    void cotizaConSaldo() {
        when(saldo.disponible(CLIENTE)).thenReturn(new BigDecimal("10.00"));

        Cotizacion c = caso.cotizar(CLIENTE, 1L, HOY, List.of("17:00", "18:00"));

        assertThat(c.saldoDisponible()).isEqualByComparingTo("10.00");
        assertThat(c.saldoAplicable()).isEqualByComparingTo("10.00");
        assertThat(c.montoConSaldo()).isEqualByComparingTo("35.00");
    }

    @Test
    @DisplayName("dado un saldo de $10, cuando reserva usándolo, entonces se descuentan $10, quedan $35 por transferencia y todo va en una transacción (RF-11)")
    void reservaConSaldoParcial() {
        when(saldo.disponible(CLIENTE)).thenReturn(new BigDecimal("10.00"));

        Reserva r = caso.reservar(CLIENTE, 1L, HOY, List.of("17:00", "18:00"), MetodoPago.TRANSFERENCIA, true).reserva();

        assertThat(r.getEstado()).isEqualTo(EstadoReserva.PENDIENTE_COMPROBANTE);
        assertThat(r.getSaldoAplicado()).isEqualByComparingTo("10.00");
        assertThat(r.montoAPagar()).isEqualByComparingTo("35.00");
        verify(saldo).usar(eq(CLIENTE), eq(99L), argThat(m -> m.compareTo(new BigDecimal("10.00")) == 0), any());
    }

    @Test
    @DisplayName("dado un saldo de $50, cuando reserva $45 usándolo, entonces queda PAGADA con saldo y solo se descuentan $45 (RF-11)")
    void saldoCubreTodo() {
        when(saldo.disponible(CLIENTE)).thenReturn(new BigDecimal("50.00"));

        Reserva r = caso.reservar(CLIENTE, 1L, HOY, List.of("17:00", "18:00"), MetodoPago.TRANSFERENCIA, true).reserva();

        assertThat(r.getEstado()).isEqualTo(EstadoReserva.PAGADA);
        assertThat(r.getMetodoPago()).isEqualTo(MetodoPago.SALDO_FAVOR);
        verify(saldo).usar(eq(CLIENTE), eq(99L), argThat(m -> m.compareTo(new BigDecimal("45.00")) == 0), any());
    }

    @Test
    @DisplayName("dado que no pide usar su saldo, cuando reserva, entonces no se toca el saldo")
    void sinUsarSaldo() {
        when(saldo.disponible(CLIENTE)).thenReturn(new BigDecimal("30.00"));

        Reserva r = caso.reservar(CLIENTE, 1L, HOY, List.of("17:00", "18:00"), MetodoPago.TRANSFERENCIA, false).reserva();

        assertThat(r.getSaldoAplicado()).isZero();
        verify(saldo, never()).usar(any(), any(), any(), any());
    }

    @Test
    @DisplayName("dado un cliente, cuando reserva, entonces se avisa a los administradores de la nueva reserva (RF-16)")
    void avisaNuevaReserva() {
        ReservaCreada creada = caso.reservar(CLIENTE, 1L, HOY.plusDays(1), List.of("18:00", "19:00"), MetodoPago.EFECTIVO);

        verify(notificador).notificarAdministradores(eq(creada.reserva().getId()), eq(TipoAviso.NUEVA_RESERVA),
                eq("Nueva reserva"), argThat(m -> m.contains("Cancha 1") && m.contains("18:00 a 20:00")
                        && m.contains("efectivo")), eq(AHORA));
    }
}
