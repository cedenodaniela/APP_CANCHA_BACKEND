package com.canchapp.reportes.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.horarios.domain.Bloqueo;
import com.canchapp.horarios.domain.BloqueoRepository;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.horarios.domain.HorarioDia;
import com.canchapp.horarios.domain.HorarioRepository;
import com.canchapp.horarios.domain.HorarioSemanal;
import com.canchapp.horarios.domain.Tarifa;
import com.canchapp.horarios.domain.TarifaRepository;
import com.canchapp.pagos.domain.SaldoRepository;
import com.canchapp.pagos.domain.TipoMovimientoSaldo;
import com.canchapp.reportes.application.GenerarReporteUseCase.Reporte;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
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
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Reportes · ocupación, ingresos, cancelaciones e inasistencias (RF-17)")
class GenerarReporteUseCaseTest {

    private static final Instant AHORA = Instant.parse("2026-11-28T15:00:00Z");
    private static final LocalDate HOY = LocalDate.of(2026, 11, 28);

    private ReservaRepository reservas;
    private SaldoRepository saldos;
    private BloqueoRepository bloqueos;
    private GenerarReporteUseCase generar;

    @BeforeEach
    void preparar() {
        reservas = mock(ReservaRepository.class);
        saldos = mock(SaldoRepository.class);
        bloqueos = mock(BloqueoRepository.class);
        CanchaRepository canchas = mock(CanchaRepository.class);
        HorarioRepository horarios = mock(HorarioRepository.class);
        TarifaRepository tarifas = mock(TarifaRepository.class);
        UsuarioRepository usuarios = mock(UsuarioRepository.class);
        // Las franjas del complejo: de día (10:00–18:00) y de noche (18:00–24:00), todos los días.
        EnumSet<DayOfWeek> todos = EnumSet.allOf(DayOfWeek.class);
        when(tarifas.findAll()).thenReturn(List.of(
                Tarifa.de(1L, todos, new HoraDelDia(600), new HoraDelDia(1080), new BigDecimal("20.00")),
                Tarifa.de(2L, todos, new HoraDelDia(1080), new HoraDelDia(1440), new BigDecimal("25.00"))));
        when(usuarios.findById(7L)).thenReturn(Optional.of(Usuario.reconstituir(7L, "Ana", "Mera", "ana@correo.com",
                "0991234567", "HASH", Rol.CLIENTE, true, AHORA, AHORA)));
        when(canchas.findActivas()).thenReturn(List.of(
                Cancha.reconstituir(1L, "Cancha 1", "Sintético", 30, 50, null, true, AHORA, AHORA),
                Cancha.reconstituir(2L, "Cancha 2", "Sintético", 30, 50, null, true, AHORA, AHORA)));
        // De 10:00 a 24:00 todos los días: 14 horas por cancha.
        when(horarios.obtener()).thenReturn(HorarioSemanal.de(Arrays.stream(DayOfWeek.values())
                .map(d -> new HorarioDia(d, true, new HoraDelDia(600), new HoraDelDia(1440))).toList()));
        when(bloqueos.findDesde(any())).thenReturn(List.of());
        when(saldos.totalPorReservas(eq(TipoMovimientoSaldo.CANCELACION), any())).thenReturn(new BigDecimal("25.00"));
        generar = new GenerarReporteUseCase(reservas, canchas, horarios, bloqueos, tarifas, usuarios, saldos,
                Clock.fixed(AHORA, ZoneId.of("America/Guayaquil")));
    }

    private static Reserva reserva(long id, long cancha, int horas, EstadoReserva estado, MetodoPago metodo, String total,
                                   String saldo) {
        return reserva(id, cancha, 600, 600 + horas * 60, estado, metodo, total, saldo);
    }

    private static Reserva reserva(long id, long cancha, int inicio, int fin, EstadoReserva estado, MetodoPago metodo,
                                   String total, String saldo) {
        return Reserva.reconstituir(id, 7L, cancha, HOY, inicio, fin, metodo, new BigDecimal(total), estado,
                AHORA, null, null, 0L, false, new BigDecimal(saldo));
    }

    @Test
    @DisplayName("dadas reservas de un día, cuando se pide el reporte, entonces cuenta ocupación, ingresos sin saldo, cancelaciones e inasistencias")
    void reporteDeUnDia() {
        when(reservas.buscarPorEstadosEntre(any(), eq(HOY), eq(HOY))).thenReturn(List.of(
                reserva(1, 1, 2, EstadoReserva.PAGADA, MetodoPago.TRANSFERENCIA, "40.00", "10.00"),
                reserva(2, 1, 1, EstadoReserva.COMPLETADA, MetodoPago.EFECTIVO, "20.00", "0"),
                reserva(3, 2, 1, EstadoReserva.NO_ASISTIO, MetodoPago.EFECTIVO, "20.00", "0"),
                reserva(4, 2, 1, EstadoReserva.EN_VERIFICACION, MetodoPago.TRANSFERENCIA, "20.00", "0"),
                reserva(5, 2, 2, EstadoReserva.CANCELADA, MetodoPago.TRANSFERENCIA, "40.00", "0"),
                reserva(6, 2, 2, EstadoReserva.EXPIRADA, MetodoPago.TRANSFERENCIA, "40.00", "0")));

        Reporte r = generar.ejecutar(HOY, HOY);

        // 2 canchas × 14 h = 28 h; ocupan 2 + 1 + 1 + 1 = 5 h (las canceladas y expiradas liberaron el horario).
        assertThat(r.ocupacion().horasDisponibles()).isEqualByComparingTo("28.0");
        assertThat(r.ocupacion().horasReservadas()).isEqualByComparingTo("5.0");
        assertThat(r.ocupacion().porcentaje()).isEqualByComparingTo("17.9");
        assertThat(r.porCancha().get(0).ocupacion().horasReservadas()).isEqualByComparingTo("3.0");
        // Ingresos de las pagadas y completadas: transferencia $40 − $10 de saldo = $30; efectivo $20.
        assertThat(r.ingresos().transferencias()).isEqualByComparingTo("30.00");
        assertThat(r.ingresos().efectivo()).isEqualByComparingTo("20.00");
        assertThat(r.ingresos().cobrado()).isEqualByComparingTo("50.00");
        assertThat(r.ingresos().saldoAplicado()).isEqualByComparingTo("10.00");
        assertThat(r.reservas().pagadas()).isEqualTo(2);
        assertThat(r.reservas().canceladas()).isEqualTo(1);
        assertThat(r.reservas().saldoPorCancelaciones()).isEqualByComparingTo("25.00");
        assertThat(r.reservas().expiradas()).isEqualTo(1);
        assertThat(r.reservas().inasistencias()).isEqualTo(1);
        assertThat(r.porDia()).singleElement().satisfies(d -> {
            assertThat(d.horasReservadas()).isEqualByComparingTo("5.0");
            assertThat(d.cobrado()).isEqualByComparingTo("50.00");
        });
        assertThat(r.inasistentes()).singleElement().satisfies(c -> {
            assertThat(c.nombre()).isEqualTo("Ana Mera");
            assertThat(c.telefono()).isEqualTo("0991234567");
            assertThat(c.inasistencias()).isEqualTo(1);
        });
    }

    @Test
    @DisplayName("dada una reserva de 17:30 a 18:30, cuando se pide el reporte, entonces media hora cuenta en cada franja")
    void ocupacionPorFranja() {
        when(reservas.buscarPorEstadosEntre(any(), any(), any())).thenReturn(List.of(
                reserva(1, 1, 1050, 1110, EstadoReserva.CONFIRMADA, MetodoPago.EFECTIVO, "22.50", "0")));

        Reporte r = generar.ejecutar(HOY, HOY);

        // De día: 2 canchas × 8 h = 16 h, reservada 0,5 h. De noche: 2 × 6 h = 12 h, reservada 0,5 h.
        assertThat(r.porFranja()).hasSize(2);
        assertThat(r.porFranja().get(0).inicio()).isEqualTo("10:00");
        assertThat(r.porFranja().get(0).ocupacion().horasDisponibles()).isEqualByComparingTo("16.0");
        assertThat(r.porFranja().get(0).ocupacion().porcentaje()).isEqualByComparingTo("3.1");
        assertThat(r.porFranja().get(1).fin()).isEqualTo("24:00");
        assertThat(r.porFranja().get(1).ocupacion().horasDisponibles()).isEqualByComparingTo("12.0");
        assertThat(r.porFranja().get(1).ocupacion().porcentaje()).isEqualByComparingTo("4.2");
        assertThat(r.porCancha().get(0).porFranja().get(0).ocupacion().porcentaje()).isEqualByComparingTo("6.3");
        assertThat(r.porCancha().get(1).porFranja().get(1).ocupacion().horasReservadas()).isEqualByComparingTo("0.0");
    }

    @Test
    @DisplayName("dado un bloqueo de 2 horas en la Cancha 1, cuando se pide el reporte, entonces esas horas no cuentan como disponibles")
    void bloqueosRestan() {
        when(reservas.buscarPorEstadosEntre(any(), any(), any())).thenReturn(List.of());
        when(bloqueos.findDesde(HOY)).thenReturn(List.of(
                new Bloqueo(1L, 1L, HOY, new HoraDelDia(600), new HoraDelDia(720), "Mantenimiento", AHORA)));

        Reporte r = generar.ejecutar(HOY, HOY);

        assertThat(r.porCancha().get(0).ocupacion().horasDisponibles()).isEqualByComparingTo("12.0");
        assertThat(r.porCancha().get(1).ocupacion().horasDisponibles()).isEqualByComparingTo("14.0");
    }

    @Test
    @DisplayName("dado que no se indica el rango, cuando se pide el reporte, entonces es la última semana con hoy")
    void ultimaSemana() {
        when(reservas.buscarPorEstadosEntre(any(), any(), any())).thenReturn(List.of());

        Reporte r = generar.ejecutar(null, null);

        assertThat(r.desde()).isEqualTo(HOY.minusDays(6));
        assertThat(r.hasta()).isEqualTo(HOY);
        assertThat(r.porDia()).hasSize(7);
    }

    @Test
    @DisplayName("dado un rango al revés o de más de 92 días, cuando se pide, entonces se rechaza")
    void rangoInvalido() {
        assertThatThrownBy(() -> generar.ejecutar(HOY, HOY.minusDays(1))).isInstanceOf(ReservaInvalidaException.class);
        assertThatThrownBy(() -> generar.ejecutar(HOY.minusDays(92), HOY)).isInstanceOf(ReservaInvalidaException.class);
    }
}
