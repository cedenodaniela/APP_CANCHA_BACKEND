package com.canchapp.reservas.web;

import com.canchapp.reservas.application.ConsultarDisponibilidadUseCase;
import com.canchapp.reservas.application.ConsultarDisponibilidadUseCase.Disponibilidad;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * Disponibilidad de las canchas para una fecha (RF-06). La pueden consultar el cliente y el
 * administrador.
 * <p>
 * Devuelve todo lo que la pantalla necesita ya resuelto: las fechas que se pueden elegir (RN-02), el
 * nombre de cada cancha y sus bloques con estado y precio. La app no calcula nada (AGENTS.md §4).
 */
@RestController
@RequestMapping("/api/v1/disponibilidad")
public class DisponibilidadController {

    /** Respuesta de la consulta. */
    public record DisponibilidadRespuesta(LocalDate fecha, List<LocalDate> fechasPermitidas,
                                          List<CanchaDisponibleRespuesta> canchas) {
    }

    /** Una cancha activa con sus bloques del día. */
    public record CanchaDisponibleRespuesta(Long id, String nombre, List<BloqueRespuesta> bloques) {
    }

    /**
     * Un bloque de 1 hora. El precio va como texto con escala 2 («10.00»), igual que las tarifas.
     * {@code estado} dice si está libre, reservado o bloqueado por el administrador; {@code ocupado} se
     * mantiene para los clientes que aún lo usan.
     */
    public record BloqueRespuesta(String inicio, String fin, boolean ocupado,
                                  @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal precio,
                                  ConsultarDisponibilidadUseCase.EstadoBloque estado) {
    }

    private final ConsultarDisponibilidadUseCase consultar;

    public DisponibilidadController(ConsultarDisponibilidadUseCase consultar) {
        this.consultar = consultar;
    }

    /**
     * @param canchaId opcional: sin ella se devuelven todas las canchas activas
     * @param fecha    opcional, «AAAA-MM-DD»: sin ella se consulta hoy; de hoy a hoy +
     *                 {@code diasAnticipacion} (RN-02)
     * @return 200; 400 {@code RESERVA_INVALIDA} si la fecha o la cancha no son válidas o la fecha
     *         está fuera de la anticipación; 404 {@code CANCHA_NO_ENCONTRADA} si la cancha no existe o
     *         está inactiva
     */
    @GetMapping
    public DisponibilidadRespuesta consultar(@RequestParam(required = false) String canchaId,
                                             @RequestParam(required = false) String fecha) {
        return aRespuesta(consultar.ejecutar(leerCancha(canchaId), leerFecha(fecha)));
    }

    // Los parámetros llegan como texto para responder 400 con un mensaje en español, en lugar del
    // error genérico de conversión de Spring.
    private static Long leerCancha(String canchaId) {
        if (canchaId == null || canchaId.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(canchaId.trim());
        } catch (NumberFormatException e) {
            throw ReservaInvalidaException.datos("La cancha no es válida.");
        }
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

    private static DisponibilidadRespuesta aRespuesta(Disponibilidad d) {
        return new DisponibilidadRespuesta(d.fecha(), d.fechasPermitidas(), d.canchas().stream()
                .map(c -> new CanchaDisponibleRespuesta(c.canchaId(), c.nombre(), c.bloques().stream()
                        .map(b -> new BloqueRespuesta(b.inicio(), b.fin(), b.ocupado(), b.precio(), b.estado()))
                        .toList()))
                .toList());
    }
}
