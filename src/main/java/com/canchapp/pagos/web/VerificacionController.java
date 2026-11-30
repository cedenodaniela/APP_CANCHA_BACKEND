package com.canchapp.pagos.web;

import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.pagos.application.ListarComprobantesPendientesUseCase;
import com.canchapp.pagos.application.ListarComprobantesPendientesUseCase.ComprobantePendiente;
import com.canchapp.pagos.application.VerificarComprobanteUseCase;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.Reserva;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Verificación de comprobantes de transferencia (RF-09). Solo el administrador.
 * <p>
 * La imagen de cada comprobante se pide a {@code GET /api/v1/reservas/{id}/comprobante} (RF-08).
 */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('ADMINISTRADOR')")
public class VerificacionController {

    /** Un comprobante por revisar. {@code total} es el monto que debió transferir el cliente. */
    public record ComprobantePendienteRespuesta(Long reservaId, String cliente, String telefono, Long canchaId,
                                                String cancha, LocalDate fecha, String inicio, String fin,
                                                @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal total,
                                                Instant subidoEn, boolean cancelacionSolicitada,
                                                @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal montoEsperado) {
    }

    /** Motivo del rechazo, obligatorio (RN-06). */
    public record SolicitudRechazo(String motivo) {
    }

    /** El estado de la reserva después de revisarla. */
    public record VerificacionRespuesta(Long reservaId, EstadoReserva estado) {
    }

    private final ListarComprobantesPendientesUseCase listar;
    private final VerificarComprobanteUseCase verificar;

    public VerificacionController(ListarComprobantesPendientesUseCase listar, VerificarComprobanteUseCase verificar) {
        this.listar = listar;
        this.verificar = verificar;
    }

    /** @return 200 con los comprobantes en verificación, del más antiguo al más reciente; 403 si no es administrador */
    @GetMapping("/comprobantes/pendientes")
    public List<ComprobantePendienteRespuesta> pendientes() {
        return listar.ejecutar().stream().map(VerificacionController::aRespuesta).toList();
    }

    /**
     * @return 200 con la reserva {@code PAGADA}; 404 si no existe; 409 {@code TRANSICION_INVALIDA} si ya
     *         no está en verificación o {@code RESERVA_MODIFICADA} si otro administrador la cambió
     */
    @PostMapping("/reservas/{id}/aprobar")
    public VerificacionRespuesta aprobar(@PathVariable Long id) {
        Reserva r = verificar.aprobar(id);
        return new VerificacionRespuesta(r.getId(), r.getEstado());
    }

    /**
     * @return 200 con la reserva {@code RECHAZADA} y el horario liberado; 400 si falta el motivo; los
     *         mismos 404 y 409 que aprobar
     */
    @PostMapping("/reservas/{id}/rechazar")
    public VerificacionRespuesta rechazar(@PathVariable Long id, @RequestBody SolicitudRechazo solicitud) {
        Reserva r = verificar.rechazar(id, solicitud == null ? null : solicitud.motivo());
        return new VerificacionRespuesta(r.getId(), r.getEstado());
    }

    private static ComprobantePendienteRespuesta aRespuesta(ComprobantePendiente c) {
        return new ComprobantePendienteRespuesta(c.reservaId(), c.cliente(), c.telefono(), c.canchaId(), c.cancha(),
                c.fecha(), new HoraDelDia(c.minutoInicio()).texto(), new HoraDelDia(c.minutoFin()).texto(), c.total(),
                c.subidoEn(), c.cancelacionSolicitada(), c.montoEsperado());
    }
}
