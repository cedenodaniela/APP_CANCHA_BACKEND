package com.canchapp.reportes.application;

import com.canchapp.reportes.application.ConsultarTableroUseCase.Tablero;
import com.canchapp.reportes.application.GenerarReporteUseCase.Ingresos;
import com.canchapp.reportes.application.GenerarReporteUseCase.Ocupacion;
import com.canchapp.reportes.application.GenerarReporteUseCase.Reporte;
import com.canchapp.reservas.application.ConsultarAgendaUseCase;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Reportes · tablero del panel (RF-19)")
class ConsultarTableroUseCaseTest {

    /** 28/11/2026 a las 22:00 en Calceta: ya es 29 en UTC, pero el tablero es del 28. */
    private static final Instant AHORA = Instant.parse("2026-11-29T03:00:00Z");
    private static final LocalDate HOY = LocalDate.of(2026, 11, 28);

    @Test
    @DisplayName("dado un día con reservas y pagos, cuando se pide el tablero, entonces usa la ocupación y el cobrado del reporte de ese día, sin el saldo aplicado")
    void tableroDelDia() {
        GenerarReporteUseCase reportes = mock(GenerarReporteUseCase.class);
        ReservaRepository reservas = mock(ReservaRepository.class);
        Ocupacion ocupacion = new Ocupacion(new BigDecimal("28.00"), new BigDecimal("7.00"), new BigDecimal("25.0"));
        Ingresos ingresos = new Ingresos(new BigDecimal("40.00"), new BigDecimal("25.00"), new BigDecimal("65.00"),
                new BigDecimal("20.00"));
        when(reportes.ejecutar(HOY, HOY)).thenReturn(new Reporte(HOY, HOY, ocupacion, List.of(), List.of(), ingresos,
                null, List.of(), List.of()));
        when(reservas.buscarPorEstadosEntre(ConsultarAgendaUseCase.EN_AGENDA, HOY, HOY))
                .thenReturn(List.of(mock(Reserva.class), mock(Reserva.class), mock(Reserva.class)));
        when(reservas.buscarEnVerificacion()).thenReturn(List.of(mock(Reserva.class), mock(Reserva.class)));

        Tablero t = new ConsultarTableroUseCase(reportes, reservas, Clock.fixed(AHORA, ZoneId.of("America/Guayaquil")))
                .ejecutar(null);

        assertThat(t.fecha()).isEqualTo(HOY);
        assertThat(t.reservasDelDia()).isEqualTo(3);
        assertThat(t.comprobantesPorVerificar()).isEqualTo(2);
        assertThat(t.ocupacion().porcentaje()).isEqualByComparingTo("25.0");
        assertThat(t.cobrado().transferencias()).isEqualByComparingTo("40.00");
        assertThat(t.cobrado().efectivo()).isEqualByComparingTo("25.00");
        assertThat(t.cobrado().total()).isEqualByComparingTo("65.00");
    }
}
