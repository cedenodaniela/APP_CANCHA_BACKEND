package com.canchapp.reservas.web;

import com.canchapp.horarios.domain.Bloqueo;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.reservas.application.ConsultarAgendaUseCase;
import com.canchapp.reservas.application.ConsultarAgendaUseCase.Agenda;
import com.canchapp.reservas.application.ConsultarAgendaUseCase.ReservaDelDia;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * Agenda del día del administrador (RF-15): lo que pasa hoy (o en otra fecha) en cada cancha.
 * Solo el administrador.
 */
@RestController
@RequestMapping("/api/v1/agenda")
@PreAuthorize("hasRole('ADMINISTRADOR')")
public class AgendaController {

    public record AgendaRespuesta(LocalDate fecha, List<CanchaAgendaRespuesta> canchas) {
    }

    public record CanchaAgendaRespuesta(Long id, String nombre, boolean activa, List<ReservaAgendaRespuesta> reservas,
                                        List<BloqueoAgendaRespuesta> bloqueos) {
    }

    /** Una reserva de la agenda, con el cliente y lo que hay que cobrar. */
    public record ReservaAgendaRespuesta(Long id, String inicio, String fin, EstadoReserva estado, MetodoPago metodoPago,
                                         @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal total,
                                         String cliente, String telefono,
                                         @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal montoAPagar) {
    }

    public record BloqueoAgendaRespuesta(Long id, String inicio, String fin, String motivo) {
    }

    private final ConsultarAgendaUseCase consultar;

    public AgendaController(ConsultarAgendaUseCase consultar) {
        this.consultar = consultar;
    }

    /**
     * @param fecha opcional, «AAAA-MM-DD»; sin ella, hoy
     * @return 200 con las canchas y sus reservas del día; 400 si la fecha no tiene ese formato; 403 si no
     *         es administrador
     */
    @GetMapping
    public AgendaRespuesta agenda(@RequestParam(required = false) String fecha) {
        return aRespuesta(consultar.ejecutar(leerFecha(fecha)));
    }

    private static LocalDate leerFecha(String fecha) {
        if (fecha == null || fecha.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(fecha.trim());
        } catch (DateTimeParseException e) {
            throw ReservaInvalidaException.datos("La fecha debe tener el formato AAAA-MM-DD.");
        }
    }

    private static AgendaRespuesta aRespuesta(Agenda a) {
        return new AgendaRespuesta(a.fecha(), a.canchas().stream()
                .map(c -> new CanchaAgendaRespuesta(c.canchaId(), c.nombre(), c.activa(),
                        c.reservas().stream().map(AgendaController::aReserva).toList(),
                        c.bloqueos().stream().map(AgendaController::aBloqueo).toList()))
                .toList());
    }

    private static ReservaAgendaRespuesta aReserva(ReservaDelDia d) {
        Reserva r = d.reserva();
        return new ReservaAgendaRespuesta(r.getId(), new HoraDelDia(r.getMinutoInicio()).texto(),
                new HoraDelDia(r.getMinutoFin()).texto(), r.getEstado(), r.getMetodoPago(), r.getTotal(), d.cliente(),
                d.telefono(), r.montoAPagar());
    }

    private static BloqueoAgendaRespuesta aBloqueo(Bloqueo b) {
        return new BloqueoAgendaRespuesta(b.id(), b.inicio().texto(), b.fin().texto(), b.motivo());
    }
}
