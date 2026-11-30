package com.canchapp.pagos.web;

import com.canchapp.pagos.application.CancelarReservaUseCase;
import com.canchapp.pagos.application.CancelarReservaUseCase.Cancelacion;
import com.canchapp.pagos.application.ConsultarSaldoUseCase;
import com.canchapp.pagos.application.ConsultarSaldoUseCase.Saldo;
import com.canchapp.pagos.domain.TipoMovimientoSaldo;
import com.canchapp.reservas.domain.EstadoReserva;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Cancelación de reservas y saldo a favor del cliente (RF-12, RF-11). Solo el cliente, y solo lo suyo.
 */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('CLIENTE')")
public class SaldoController {

    /** La reserva cancelada, lo que pasó a saldo y el saldo que quedó. */
    public record CancelacionRespuesta(Long reservaId, EstadoReserva estado,
                                       @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal saldoAcreditado,
                                       @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal saldo) {
    }

    public record SaldoRespuesta(@JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal saldo,
                                 List<MovimientoRespuesta> movimientos) {
    }

    /** {@code suma} dice si el movimiento aumentó el saldo, para mostrarlo con + o − sin que la app lo deduzca. */
    public record MovimientoRespuesta(TipoMovimientoSaldo tipo, boolean suma,
                                      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal monto,
                                      Instant fecha, Long reservaId) {
    }

    private final CancelarReservaUseCase cancelar;
    private final ConsultarSaldoUseCase consultarSaldo;

    public SaldoController(CancelarReservaUseCase cancelar, ConsultarSaldoUseCase consultarSaldo) {
        this.cancelar = cancelar;
        this.consultarSaldo = consultarSaldo;
    }

    /**
     * @return 200 con la reserva {@code CANCELADA} y el saldo acreditado; 404 si no es suya; 409
     *         {@code FUERA_DE_PLAZO} (RN-09), {@code RESERVA_EN_VERIFICACION} (RN-11, se alerta al
     *         administrador) o {@code TRANSICION_INVALIDA} si ya está cerrada
     */
    @PostMapping("/reservas/{id}/cancelar")
    public CancelacionRespuesta cancelar(@PathVariable Long id, Authentication sesion) {
        Cancelacion c = cancelar.ejecutar(id, Long.valueOf(sesion.getName()));
        return new CancelacionRespuesta(c.reserva().getId(), c.reserva().getEstado(), c.saldoAcreditado(), c.saldoActual());
    }

    /** @return 200 con el saldo a favor y sus últimos movimientos, del más reciente al más antiguo */
    @GetMapping("/saldo")
    public SaldoRespuesta saldo(Authentication sesion) {
        Saldo s = consultarSaldo.ejecutar(Long.valueOf(sesion.getName()));
        return new SaldoRespuesta(s.saldo(), s.movimientos().stream()
                .map(m -> new MovimientoRespuesta(m.tipo(), m.tipo().suma(), m.monto(), m.fecha(), m.reservaId()))
                .toList());
    }
}
