package com.canchapp.reportes.web;

import com.canchapp.reportes.application.ConsultarTableroUseCase;
import com.canchapp.reportes.application.ConsultarTableroUseCase.Tablero;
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

/**
 * Tablero del panel web (RF-19): reservas, ocupación, comprobantes por verificar y cobrado de un día.
 * Solo el administrador. Todo llega calculado: el panel no suma ni divide nada.
 */
@RestController
@RequestMapping("/api/v1/tablero")
@PreAuthorize("hasRole('ADMINISTRADOR')")
public class TableroController {

    /** Horas con dos decimales y {@code porcentaje} con uno, de 0 a 100. */
    public record OcupacionRespuesta(@JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal horasDisponibles,
                                     @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal horasReservadas,
                                     @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal porcentaje) {
    }

    /** {@code total} = transferencias aprobadas + efectivo registrado, sin saldo a favor aplicado. */
    public record CobradoRespuesta(@JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal transferencias,
                                   @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal efectivo,
                                   @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal total) {
    }

    public record TableroRespuesta(LocalDate fecha, int reservasDelDia, OcupacionRespuesta ocupacion,
                                   int comprobantesPorVerificar, CobradoRespuesta cobrado) {
    }

    private final ConsultarTableroUseCase consultar;

    public TableroController(ConsultarTableroUseCase consultar) {
        this.consultar = consultar;
    }

    /**
     * @param fecha opcional, «AAAA-MM-DD»; sin ella, hoy en el complejo
     * @return 200 con el tablero; 400 si la fecha no tiene ese formato; 403 si no es administrador
     */
    @GetMapping
    public TableroRespuesta tablero(@RequestParam(required = false) String fecha) {
        Tablero t = consultar.ejecutar(leerFecha(fecha));
        var o = t.ocupacion();
        var c = t.cobrado();
        return new TableroRespuesta(t.fecha(), t.reservasDelDia(),
                new OcupacionRespuesta(o.horasDisponibles(), o.horasReservadas(), o.porcentaje()),
                t.comprobantesPorVerificar(), new CobradoRespuesta(c.transferencias(), c.efectivo(), c.total()));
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
}
