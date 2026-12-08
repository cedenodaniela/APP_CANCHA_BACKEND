package com.canchapp.reportes.web;

import com.canchapp.reportes.application.GenerarReporteUseCase;
import com.canchapp.reportes.application.GenerarReporteUseCase.Reporte;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * Reportes del administrador (RF-17): ocupación por cancha y franja, ingresos, cancelaciones e inasistencias
 * con la lista de clientes, y su exportación a CSV para el panel web (RF-23). Solo el administrador.
 */
@RestController
@RequestMapping("/api/v1/reportes")
@PreAuthorize("hasRole('ADMINISTRADOR')")
public class ReporteController {

    public record ReporteRespuesta(LocalDate desde, LocalDate hasta, OcupacionRespuesta ocupacion,
                                   List<CanchaOcupacionRespuesta> porCancha, List<FranjaRespuesta> porFranja,
                                   IngresosRespuesta ingresos, ReservasRespuesta reservas, List<DiaRespuesta> porDia,
                                   List<InasistenteRespuesta> inasistentes) {
    }

    public record OcupacionRespuesta(@JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal horasDisponibles,
                                     @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal horasReservadas,
                                     @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal porcentaje) {
    }

    public record CanchaOcupacionRespuesta(Long id, String nombre, OcupacionRespuesta ocupacion, List<FranjaRespuesta> porFranja) {
    }

    /** Ocupación de una franja de las tarifas («HH:mm»). */
    public record FranjaRespuesta(String inicio, String fin, OcupacionRespuesta ocupacion) {
    }

    /** Un cliente que no llegó a una o más reservas del rango (RN-08). */
    public record InasistenteRespuesta(Long clienteId, String nombre, String telefono, int inasistencias) {
    }

    /** {@code cobrado} = transferencias + efectivo; el saldo a favor aplicado va aparte. */
    public record IngresosRespuesta(@JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal transferencias,
                                    @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal efectivo,
                                    @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal cobrado,
                                    @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal saldoAplicado) {
    }

    public record ReservasRespuesta(int pagadas, int canceladas,
                                    @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal saldoPorCancelaciones,
                                    int expiradas, int rechazadas, int inasistencias) {
    }

    public record DiaRespuesta(LocalDate fecha, @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal horasReservadas,
                               @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal cobrado) {
    }

    private final GenerarReporteUseCase generar;

    public ReporteController(GenerarReporteUseCase generar) {
        this.generar = generar;
    }

    /**
     * @param desde opcional, «AAAA-MM-DD»; sin ella, hace 6 días
     * @param hasta opcional, «AAAA-MM-DD»; sin ella, hoy
     * @return 200 con el reporte; 400 si las fechas no sirven o el rango pasa de 92 días; 403 si no es
     *         administrador
     */
    @GetMapping
    public ReporteRespuesta reporte(@RequestParam(required = false) String desde,
                                    @RequestParam(required = false) String hasta) {
        return aRespuesta(generar.ejecutar(leer(desde), leer(hasta)));
    }

    /**
     * El mismo reporte en CSV, para el panel web (RF-23). Lo genera el backend para que el filtro, los
     * permisos y la zona horaria se apliquen en un solo lugar y los valores sean los de la pantalla.
     *
     * @param desde opcional, «AAAA-MM-DD»; sin ella, hace 6 días
     * @param hasta opcional, «AAAA-MM-DD»; sin ella, hoy
     * @return 200 con el archivo {@code text/csv} en UTF-8; 400 si las fechas no sirven o el rango pasa de
     *         92 días; 403 si no es administrador
     * @see ReporteCsv
     */
    @GetMapping("/csv")
    @ApiResponse(responseCode = "200", description = "Archivo CSV (UTF-8 con BOM, separado por punto y coma)",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    public ResponseEntity<byte[]> csv(@RequestParam(required = false) String desde,
                                      @RequestParam(required = false) String hasta) {
        Reporte reporte = generar.ejecutar(leer(desde), leer(hasta));
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(ReporteCsv.nombreArchivo(reporte)).build().toString())
                .body(ReporteCsv.generar(reporte).getBytes(StandardCharsets.UTF_8));
    }

    private static LocalDate leer(String fecha) {
        if (fecha == null || fecha.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(fecha.trim());
        } catch (DateTimeParseException e) {
            throw ReservaInvalidaException.datos("La fecha debe tener el formato AAAA-MM-DD.");
        }
    }

    private static OcupacionRespuesta aOcupacion(GenerarReporteUseCase.Ocupacion o) {
        return new OcupacionRespuesta(o.horasDisponibles(), o.horasReservadas(), o.porcentaje());
    }

    private static List<FranjaRespuesta> aFranjas(List<GenerarReporteUseCase.OcupacionFranja> franjas) {
        return franjas.stream().map(f -> new FranjaRespuesta(f.inicio(), f.fin(), aOcupacion(f.ocupacion()))).toList();
    }

    private static ReporteRespuesta aRespuesta(Reporte r) {
        return new ReporteRespuesta(r.desde(), r.hasta(), aOcupacion(r.ocupacion()),
                r.porCancha().stream().map(c -> new CanchaOcupacionRespuesta(c.canchaId(), c.nombre(), aOcupacion(c.ocupacion()),
                        aFranjas(c.porFranja()))).toList(),
                aFranjas(r.porFranja()),
                new IngresosRespuesta(r.ingresos().transferencias(), r.ingresos().efectivo(), r.ingresos().cobrado(),
                        r.ingresos().saldoAplicado()),
                new ReservasRespuesta(r.reservas().pagadas(), r.reservas().canceladas(), r.reservas().saldoPorCancelaciones(),
                        r.reservas().expiradas(), r.reservas().rechazadas(), r.reservas().inasistencias()),
                r.porDia().stream().map(d -> new DiaRespuesta(d.fecha(), d.horasReservadas(), d.cobrado())).toList(),
                r.inasistentes().stream().map(i -> new InasistenteRespuesta(i.clienteId(), i.nombre(), i.telefono(),
                        i.inasistencias())).toList());
    }
}
