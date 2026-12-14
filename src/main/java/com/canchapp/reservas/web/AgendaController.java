package com.canchapp.reservas.web;

import com.canchapp.horarios.domain.Bloqueo;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.horarios.domain.HorarioDia;
import com.canchapp.reservas.application.ConsultarAgendaSemanalUseCase;
import com.canchapp.reservas.application.ConsultarAgendaSemanalUseCase.AgendaSemanal;
import com.canchapp.reservas.application.ConsultarAgendaSemanalUseCase.ReservaSemana;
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
 * Agenda del administrador: la del día (RF-15), que usa la app, y la semanal del panel web (RF-19).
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

    /**
     * Una reserva de la agenda, con el cliente y lo que hay que cobrar.
     *
     * @param cobrable             se puede registrar ahora el pago en efectivo (RF-10)
     * @param inasistenciaMarcable se puede marcar ahora «No asistió»: ya pasó la hora de inicio (RN-08)
     */
    public record ReservaAgendaRespuesta(Long id, String inicio, String fin, EstadoReserva estado, MetodoPago metodoPago,
                                         @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal total,
                                         String cliente, String telefono,
                                         @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal montoAPagar,
                                         boolean cobrable, boolean inasistenciaMarcable) {
    }

    public record BloqueoAgendaRespuesta(Long id, String inicio, String fin, String motivo) {
    }

    /**
     * Agenda de lunes a domingo (RF-19).
     *
     * @param minutosBloque duración de un bloque de reserva (RN-01): el panel dibuja la grilla con este paso
     */
    public record AgendaSemanalRespuesta(LocalDate desde, LocalDate hasta, int minutosBloque,
                                         List<DiaSemanaRespuesta> dias, List<CanchaSemanaRespuesta> canchas,
                                         List<ReservaSemanaRespuesta> reservas,
                                         List<BloqueoSemanaRespuesta> bloqueos) {
    }

    /** Horario de atención de una fecha; {@code apertura} y {@code cierre} son {@code null} si cierra. */
    public record DiaSemanaRespuesta(LocalDate fecha, boolean abierto, String apertura, String cierre) {
    }

    public record CanchaSemanaRespuesta(Long id, String nombre, boolean activa) {
    }

    /**
     * Una reserva de la semana.
     *
     * @param cancelable       el administrador puede cancelarla ahora (mismo plazo que RF-12)
     * @param tieneComprobante tiene un comprobante de transferencia que se puede abrir (RF-20)
     * @param cobrable             se puede registrar ahora el pago en efectivo (RF-10)
     * @param inasistenciaMarcable se puede marcar ahora «No asistió»: ya pasó la hora de inicio (RN-08)
     */
    public record ReservaSemanaRespuesta(Long id, Long canchaId, LocalDate fecha, String inicio, String fin,
                                         EstadoReserva estado, MetodoPago metodoPago,
                                         @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal total,
                                         @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal montoAPagar,
                                         String cliente, String telefono, boolean cancelable,
                                         boolean tieneComprobante, boolean cobrable, boolean inasistenciaMarcable) {
    }

    /** {@code canchaId} es {@code null} si el bloqueo es de todo el complejo. */
    public record BloqueoSemanaRespuesta(Long id, Long canchaId, LocalDate fecha, String inicio, String fin,
                                         String motivo) {
    }

    private final ConsultarAgendaUseCase consultar;
    private final ConsultarAgendaSemanalUseCase consultarSemana;

    public AgendaController(ConsultarAgendaUseCase consultar, ConsultarAgendaSemanalUseCase consultarSemana) {
        this.consultar = consultar;
        this.consultarSemana = consultarSemana;
    }

    /**
     * @param fecha opcional, «AAAA-MM-DD», cualquier día de la semana; sin ella, la semana de hoy
     * @return 200 con la semana de lunes a domingo que contiene la fecha; 400 si la fecha no tiene ese
     *         formato; 403 si no es administrador
     */
    @GetMapping("/semana")
    public AgendaSemanalRespuesta semana(@RequestParam(required = false) String fecha) {
        AgendaSemanal a = consultarSemana.ejecutar(leerFecha(fecha));
        return new AgendaSemanalRespuesta(a.desde(), a.hasta(), Reserva.MINUTOS_BLOQUE,
                a.dias().stream().map(d -> aDia(d.fecha(), d.horario())).toList(),
                a.canchas().stream().map(c -> new CanchaSemanaRespuesta(c.getId(), c.getNombre(), c.isActiva())).toList(),
                a.reservas().stream().map(AgendaController::aReservaSemana).toList(),
                a.bloqueos().stream().map(b -> new BloqueoSemanaRespuesta(b.id(), b.canchaId(), b.fecha(),
                        b.inicio().texto(), b.fin().texto(), b.motivo())).toList());
    }

    private static DiaSemanaRespuesta aDia(LocalDate fecha, HorarioDia h) {
        return h.abierto()
                ? new DiaSemanaRespuesta(fecha, true, h.apertura().texto(), h.cierre().texto())
                : new DiaSemanaRespuesta(fecha, false, null, null);
    }

    private static ReservaSemanaRespuesta aReservaSemana(ReservaSemana s) {
        Reserva r = s.reserva();
        return new ReservaSemanaRespuesta(r.getId(), r.getCanchaId(), r.getFecha(),
                new HoraDelDia(r.getMinutoInicio()).texto(), new HoraDelDia(r.getMinutoFin()).texto(), r.getEstado(),
                r.getMetodoPago(), r.getTotal(), r.montoAPagar(), s.cliente(), s.telefono(), s.cancelable(),
                s.tieneComprobante(), s.cobrable(), s.inasistenciaMarcable());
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
                d.telefono(), r.montoAPagar(), d.cobrable(), d.inasistenciaMarcable());
    }

    private static BloqueoAgendaRespuesta aBloqueo(Bloqueo b) {
        return new BloqueoAgendaRespuesta(b.id(), b.inicio().texto(), b.fin().texto(), b.motivo());
    }
}
