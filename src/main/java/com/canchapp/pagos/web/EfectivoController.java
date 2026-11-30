package com.canchapp.pagos.web;

import com.canchapp.pagos.application.CobrarEfectivoUseCase;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.Reserva;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reservas en efectivo en el complejo (RF-10): el administrador registra el pago o la inasistencia.
 * Solo el administrador.
 */
@RestController
@RequestMapping("/api/v1/reservas/{id}")
@PreAuthorize("hasRole('ADMINISTRADOR')")
public class EfectivoController {

    /** El estado en que quedó la reserva. */
    public record EfectivoRespuesta(Long reservaId, EstadoReserva estado) {
    }

    private final CobrarEfectivoUseCase cobrar;

    public EfectivoController(CobrarEfectivoUseCase cobrar) {
        this.cobrar = cobrar;
    }

    /**
     * @return 200 con la reserva {@code PAGADA}; 404 si no existe; 409 {@code TRANSICION_INVALIDA} si no
     *         está confirmada en efectivo o {@code RESERVA_MODIFICADA} si otra persona la cambió
     */
    @PostMapping("/pago-efectivo")
    public EfectivoRespuesta registrarPago(@PathVariable Long id) {
        return respuesta(cobrar.registrarPago(id));
    }

    /** @return 200 con la reserva {@code NO_ASISTIO}; los mismos 404 y 409 que el pago (RN-08) */
    @PostMapping("/inasistencia")
    public EfectivoRespuesta marcarInasistencia(@PathVariable Long id) {
        return respuesta(cobrar.marcarInasistencia(id));
    }

    private static EfectivoRespuesta respuesta(Reserva r) {
        return new EfectivoRespuesta(r.getId(), r.getEstado());
    }
}
