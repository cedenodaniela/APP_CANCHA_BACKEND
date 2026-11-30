package com.canchapp.reservas.web;

import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.reservas.application.ReservarCanchaUseCase;
import com.canchapp.reservas.application.ReservarCanchaUseCase.Cotizacion;
import com.canchapp.reservas.application.ReservarCanchaUseCase.ReservaCreada;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * Reservas del cliente (RF-07).
 * <p>
 * {@code POST /reservas/cotizacion} devuelve el total sin guardar nada, para la pantalla de
 * confirmación; {@code POST /reservas} crea la reserva y bloquea el horario. Solo el cliente
 * reserva: su id sale del token, nunca del cuerpo.
 */
@RestController
@RequestMapping("/api/v1/reservas")
@PreAuthorize("hasRole('CLIENTE')")
public class ReservaController {

    /**
     * Lo que el cliente quiere reservar.
     *
     * @param fecha   «AAAA-MM-DD»
     * @param bloques el inicio de cada bloque de 30 minutos («17:30»), seguidos y al menos 2 (RN-01)
     */
    public record ReservaSolicitud(Long canchaId, String fecha, List<String> bloques) {
    }

    /** El total y el plazo para el comprobante, calculados por el backend. */
    public record CotizacionRespuesta(Long canchaId, String cancha, LocalDate fecha, String inicio, String fin,
                                      MetodoPago metodoPago,
                                      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal total,
                                      int minutosParaComprobante) {
    }

    /** La reserva creada. {@code venceComprobanteEn} es el instante límite para subir el comprobante (RN-05). */
    public record ReservaRespuesta(Long id, Long canchaId, String cancha, LocalDate fecha, String inicio, String fin,
                                   EstadoReserva estado, MetodoPago metodoPago,
                                   @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal total,
                                   Instant venceComprobanteEn) {
    }

    private final ReservarCanchaUseCase reservar;

    public ReservaController(ReservarCanchaUseCase reservar) {
        this.reservar = reservar;
    }

    /**
     * @return 200 con el total; 400 {@code RESERVA_INVALIDA} o {@code HORARIO_INVALIDO} si los bloques
     *         no cumplen RN-01 o no se ofrecen; 404 si la cancha no existe; 409 {@code HORARIO_OCUPADO}
     *         si alguno ya está reservado o bloqueado; 403 si no es cliente
     */
    @PostMapping("/cotizacion")
    public CotizacionRespuesta cotizar(@RequestBody ReservaSolicitud solicitud) {
        Cotizacion c = reservar.cotizar(solicitud.canchaId(), leerFecha(solicitud.fecha()), solicitud.bloques());
        return new CotizacionRespuesta(c.canchaId(), c.cancha(), c.fecha(), texto(c.minutoInicio()),
                texto(c.minutoFin()), MetodoPago.TRANSFERENCIA, c.total(), c.minutosParaComprobante());
    }

    /**
     * @return 201 con la reserva en {@code PENDIENTE_COMPROBANTE}; los mismos errores que la
     *         cotización. Si otro cliente tomó el horario en el mismo instante, 409
     *         {@code HORARIO_OCUPADO} (RN-04)
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReservaRespuesta reservar(@RequestBody ReservaSolicitud solicitud, @AuthenticationPrincipal Jwt jwt) {
        ReservaCreada creada = reservar.reservar(Long.valueOf(jwt.getSubject()), solicitud.canchaId(),
                leerFecha(solicitud.fecha()), solicitud.bloques());
        Reserva r = creada.reserva();
        return new ReservaRespuesta(r.getId(), r.getCanchaId(), creada.cancha(), r.getFecha(), texto(r.getMinutoInicio()),
                texto(r.getMinutoFin()), r.getEstado(), r.getMetodoPago(), r.getTotal(), r.getVenceComprobanteEn());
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

    private static String texto(int minutos) {
        return new HoraDelDia(minutos).texto();
    }
}
