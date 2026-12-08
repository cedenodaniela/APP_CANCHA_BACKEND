package com.canchapp.pagos.web;

import com.canchapp.pagos.application.CancelarReservaUseCase;
import com.canchapp.pagos.application.CancelarReservaUseCase.Cancelacion;
import com.canchapp.reservas.domain.EstadoReserva;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

/**
 * El administrador cancela la reserva de un cliente desde la agenda del panel (RF-19), con las reglas de
 * RF-12. Es un endpoint aparte del de {@link SaldoController}, que solo cancela reservas propias.
 */
@RestController
@RequestMapping("/api/v1/agenda/reservas")
@PreAuthorize("hasRole('ADMINISTRADOR')")
public class CancelacionAdministradorController {

    /** La reserva cancelada y cuánto pasó al saldo a favor del cliente. */
    public record CancelacionAdministradorRespuesta(Long reservaId, EstadoReserva estado,
                                                    @JsonFormat(shape = JsonFormat.Shape.STRING)
                                                    BigDecimal saldoAcreditado) {
    }

    private final CancelarReservaUseCase cancelar;

    public CancelacionAdministradorController(CancelarReservaUseCase cancelar) {
        this.cancelar = cancelar;
    }

    /**
     * @return 200 con la reserva {@code CANCELADA}; 404 si no existe; 409 {@code FUERA_DE_PLAZO} (RN-09),
     *         {@code RESERVA_EN_VERIFICACION} (RN-11) o {@code TRANSICION_INVALIDA} si ya está cerrada
     */
    @PostMapping("/{id}/cancelar")
    public CancelacionAdministradorRespuesta cancelar(@PathVariable Long id) {
        Cancelacion c = cancelar.ejecutarComoAdministrador(id);
        return new CancelacionAdministradorRespuesta(c.reserva().getId(), c.reserva().getEstado(), c.saldoAcreditado());
    }
}
