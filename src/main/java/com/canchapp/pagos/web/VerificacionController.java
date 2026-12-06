package com.canchapp.pagos.web;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.security.core.Authentication;
import com.canchapp.pagos.domain.RevisionesComprobante;
import com.canchapp.pagos.application.ConsultarHistorialComprobantesUseCase;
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

    /**
     * Un comprobante del historial. {@code resultado}, {@code revisadoEn} y {@code revisadoPor} faltan si
     * está por revisar; los dos últimos también si se revisó antes de que se guardaran (V14).
     */
    public record ComprobanteHistorialRespuesta(Long reservaId, String cliente, String telefono, String cancha,
                                                LocalDate fecha, String inicio, String fin,
                                                @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal total,
                                                @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal montoEsperado,
                                                EstadoReserva estadoReserva, Instant subidoEn,
                                                RevisionesComprobante.Resultado resultado, Instant revisadoEn,
                                                String revisadoPor, String motivoRechazo) {
    }

    public record PaginaComprobantesRespuesta(List<ComprobanteHistorialRespuesta> comprobantes, int pagina, int tamano,
                                              long total) {
    }

    private final ListarComprobantesPendientesUseCase listar;
    private final VerificarComprobanteUseCase verificar;
    private final ConsultarHistorialComprobantesUseCase historial;

    public VerificacionController(ListarComprobantesPendientesUseCase listar, VerificarComprobanteUseCase verificar,
                                  ConsultarHistorialComprobantesUseCase historial) {
        this.listar = listar;
        this.verificar = verificar;
        this.historial = historial;
    }

    /**
     * Historial de comprobantes, del más reciente al más antiguo (RF-09).
     *
     * @param estado {@code POR_REVISAR}, {@code APROBADOS}, {@code RECHAZADOS} o {@code TODOS} (por defecto)
     * @param pagina desde 0
     * @param tamano de 1 a 50
     * @return 200 con la página; 400 si la página o el tamaño no sirven; 403 si no es administrador
     */
    @GetMapping("/comprobantes")
    public PaginaComprobantesRespuesta historial(@RequestParam(defaultValue = "TODOS") RevisionesComprobante.Filtro estado,
                                                 @RequestParam(defaultValue = "0") int pagina,
                                                 @RequestParam(defaultValue = "20") int tamano) {
        RevisionesComprobante.Pagina p = historial.ejecutar(estado, pagina, tamano);
        return new PaginaComprobantesRespuesta(p.comprobantes().stream().map(c -> new ComprobanteHistorialRespuesta(
                c.reservaId(), c.cliente(), c.telefono(), c.cancha(), c.fecha(), new HoraDelDia(c.minutoInicio()).texto(),
                new HoraDelDia(c.minutoFin()).texto(), c.total(), c.montoEsperado(), c.estadoReserva(), c.subidoEn(),
                c.resultado(), c.revisadoEn(), c.revisadoPor(), c.motivoRechazo())).toList(),
                p.pagina(), p.tamano(), p.total());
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
    public VerificacionRespuesta aprobar(@PathVariable Long id, Authentication sesion) {
        Reserva r = verificar.aprobar(id, Long.valueOf(sesion.getName()));
        return new VerificacionRespuesta(r.getId(), r.getEstado());
    }

    /**
     * @return 200 con la reserva {@code RECHAZADA} y el horario liberado; 400 si falta el motivo; los
     *         mismos 404 y 409 que aprobar
     */
    @PostMapping("/reservas/{id}/rechazar")
    public VerificacionRespuesta rechazar(@PathVariable Long id, @RequestBody SolicitudRechazo solicitud,
                                          Authentication sesion) {
        Reserva r = verificar.rechazar(id, solicitud == null ? null : solicitud.motivo(), Long.valueOf(sesion.getName()));
        return new VerificacionRespuesta(r.getId(), r.getEstado());
    }

    private static ComprobantePendienteRespuesta aRespuesta(ComprobantePendiente c) {
        return new ComprobantePendienteRespuesta(c.reservaId(), c.cliente(), c.telefono(), c.canchaId(), c.cancha(),
                c.fecha(), new HoraDelDia(c.minutoInicio()).texto(), new HoraDelDia(c.minutoFin()).texto(), c.total(),
                c.subidoEn(), c.cancelacionSolicitada(), c.montoEsperado());
    }
}
