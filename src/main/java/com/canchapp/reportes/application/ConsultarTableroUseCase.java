package com.canchapp.reportes.application;

import com.canchapp.reportes.application.GenerarReporteUseCase.Ingresos;
import com.canchapp.reportes.application.GenerarReporteUseCase.Ocupacion;
import com.canchapp.reportes.application.GenerarReporteUseCase.Reporte;
import com.canchapp.reservas.application.ConsultarAgendaUseCase;
import com.canchapp.reservas.domain.ReservaRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;

/**
 * Tablero del panel web (RF-19): lo esencial de un día para el administrador.
 * <ul>
 *   <li><b>Reservas del día:</b> las mismas que muestra la Agenda del día (RF-15).</li>
 *   <li><b>Ocupación del día:</b> la misma de los reportes (RF-17) para ese día.</li>
 *   <li><b>Comprobantes por verificar:</b> todos los que esperan revisión, de cualquier fecha (RF-20).</li>
 *   <li><b>Cobrado del día:</b> transferencias aprobadas y efectivo registrado de las reservas de ese día,
 *   sin el saldo a favor aplicado ni las reservas pendientes o en verificación. Se cuenta por la fecha de
 *   juego, como en los reportes, para que el tablero y el reporte de un mismo día coincidan.</li>
 * </ul>
 * Reutiliza {@link GenerarReporteUseCase}: la ocupación y el dinero se calculan en un solo lugar.
 *
 * @see "RF-19 · Tablero y agenda semanal"
 */
public class ConsultarTableroUseCase {

    /** Dinero cobrado: {@code total} = transferencias + efectivo. El saldo aplicado no es dinero nuevo. */
    public record Cobrado(BigDecimal transferencias, BigDecimal efectivo, BigDecimal total) {
    }

    public record Tablero(LocalDate fecha, int reservasDelDia, Ocupacion ocupacion, int comprobantesPorVerificar,
                          Cobrado cobrado) {
    }

    private final GenerarReporteUseCase reportes;
    private final ReservaRepository reservas;
    private final Clock reloj;

    public ConsultarTableroUseCase(GenerarReporteUseCase reportes, ReservaRepository reservas, Clock reloj) {
        this.reportes = reportes;
        this.reservas = reservas;
        this.reloj = reloj;
    }

    /** @param fecha {@code null} para hoy */
    public Tablero ejecutar(LocalDate fecha) {
        LocalDate dia = fecha == null ? LocalDate.now(reloj) : fecha;
        Reporte reporte = reportes.ejecutar(dia, dia);
        Ingresos ingresos = reporte.ingresos();
        int delDia = reservas.buscarPorEstadosEntre(ConsultarAgendaUseCase.EN_AGENDA, dia, dia).size();
        return new Tablero(dia, delDia, reporte.ocupacion(), reservas.buscarEnVerificacion().size(),
                new Cobrado(ingresos.transferencias(), ingresos.efectivo(), ingresos.cobrado()));
    }
}
