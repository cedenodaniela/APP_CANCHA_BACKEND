package com.canchapp.reservas.web;

import com.canchapp.configuracion.domain.Complejo;
import com.canchapp.configuracion.domain.TipoCuenta;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.reservas.application.ConsultarReservasUseCase;
import com.canchapp.reservas.application.ConsultarReservasUseCase.ReservaDetalle;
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
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * Reservas del cliente (RF-07, RF-08).
 * <p>
 * {@code POST /reservas/cotizacion} devuelve el total sin guardar nada, para la pantalla de
 * confirmación; {@code POST /reservas} crea la reserva y bloquea el horario. Solo el cliente
 * reserva: su id sale del token, nunca del cuerpo.
 * <p>
 * {@code GET /reservas/{id}} devuelve una reserva con los datos para pagarla por transferencia, y
 * {@code GET /reservas/en-curso} las que esperan comprobante, para volver a ellas (RF-08).
 */
@RestController
@RequestMapping("/api/v1/reservas")
public class ReservaController {

    private static final String ROL_ADMINISTRADOR = "ROLE_ADMINISTRADOR";

    /**
     * Lo que el cliente quiere reservar.
     *
     * @param fecha   «AAAA-MM-DD»
     * @param bloques el inicio de cada bloque de 30 minutos («17:30»), seguidos y al menos 2 (RN-01)
     */
    /** @param usarSaldo usar el saldo a favor del cliente (RF-11); sin él, no se usa */
    public record ReservaSolicitud(Long canchaId, String fecha, List<String> bloques, MetodoPago metodoPago,
                                   Boolean usarSaldo) {
    }

    /** Un método de pago y si el cliente puede usarlo ahora; si no, el motivo para mostrarle (RF-10). */
    public record OpcionPagoRespuesta(MetodoPago metodo, boolean disponible, String motivo) {
    }

    /** El total y el plazo para el comprobante, calculados por el backend. */
    public record CotizacionRespuesta(Long canchaId, String cancha, LocalDate fecha, String inicio, String fin,
                                      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal total,
                                      int minutosParaComprobante, List<OpcionPagoRespuesta> metodosPago,
                                      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal saldoDisponible,
                                      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal saldoAplicable,
                                      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal montoConSaldo) {
    }

    /** La reserva creada. {@code venceComprobanteEn} es el instante límite para subir el comprobante (RN-05). */
    public record ReservaRespuesta(Long id, Long canchaId, String cancha, LocalDate fecha, String inicio, String fin,
                                   EstadoReserva estado, MetodoPago metodoPago,
                                   @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal total,
                                   Instant venceComprobanteEn,
                                   @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal saldoAplicado,
                                   @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal montoAPagar) {
    }

    /** Datos de la cuenta del complejo para la transferencia (RF-03). */
    public record DatosBancarios(String banco, TipoCuenta tipoCuenta, String numeroCuenta, String titular) {
    }

    /**
     * Una reserva con lo que la pantalla de pago necesita. {@code venceComprobanteEn} es el límite para
     * subir el comprobante; el contador de la app sale de ahí (RN-05).
     */
    public record ReservaDetalleRespuesta(Long id, Long canchaId, String cancha, LocalDate fecha, String inicio,
                                          String fin, EstadoReserva estado, MetodoPago metodoPago,
                                          @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal total,
                                          Instant venceComprobanteEn, String motivoRechazo,
                                          DatosBancarios datosBancarios, boolean cancelable, Instant cancelableHasta,
                                          @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal saldoAlCancelar,
                                          @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal saldoAplicado,
                                          @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal montoAPagar) {
    }

    private final ReservarCanchaUseCase reservar;
    private final ConsultarReservasUseCase consultar;

    public ReservaController(ReservarCanchaUseCase reservar, ConsultarReservasUseCase consultar) {
        this.reservar = reservar;
        this.consultar = consultar;
    }

    /**
     * @return 200 con el total; 400 {@code RESERVA_INVALIDA} o {@code HORARIO_INVALIDO} si los bloques
     *         no cumplen RN-01 o no se ofrecen; 404 si la cancha no existe; 409 {@code HORARIO_OCUPADO}
     *         si alguno ya está reservado o bloqueado; 403 si no es cliente
     */
    @PostMapping("/cotizacion")
    @PreAuthorize("hasRole('CLIENTE')")
    public CotizacionRespuesta cotizar(@RequestBody ReservaSolicitud solicitud, Authentication sesion) {
        Cotizacion c = reservar.cotizar(usuario(sesion), solicitud.canchaId(), leerFecha(solicitud.fecha()),
                solicitud.bloques());
        return new CotizacionRespuesta(c.canchaId(), c.cancha(), c.fecha(), texto(c.minutoInicio()),
                texto(c.minutoFin()), c.total(), c.minutosParaComprobante(),
                c.metodosPago().stream().map(o -> new OpcionPagoRespuesta(o.metodo(), o.disponible(), o.motivo())).toList(),
                c.saldoDisponible(), c.saldoAplicable(), c.montoConSaldo());
    }

    /**
     * @return 201 con la reserva en {@code PENDIENTE_COMPROBANTE}; los mismos errores que la
     *         cotización. Si otro cliente tomó el horario en el mismo instante, 409
     *         {@code HORARIO_OCUPADO} (RN-04)
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('CLIENTE')")
    public ReservaRespuesta reservar(@RequestBody ReservaSolicitud solicitud, Authentication sesion) {
        ReservaCreada creada = reservar.reservar(usuario(sesion), solicitud.canchaId(),
                leerFecha(solicitud.fecha()), solicitud.bloques(), solicitud.metodoPago(),
                Boolean.TRUE.equals(solicitud.usarSaldo()));
        Reserva r = creada.reserva();
        return new ReservaRespuesta(r.getId(), r.getCanchaId(), creada.cancha(), r.getFecha(), texto(r.getMinutoInicio()),
                texto(r.getMinutoFin()), r.getEstado(), r.getMetodoPago(), r.getTotal(), r.getVenceComprobanteEn(),
                r.getSaldoAplicado(), r.montoAPagar());
    }

    /**
     * Las reservas del cliente que esperan su comprobante, de la que vence antes a la que vence
     * después. Las que vencieron se expiran al consultarlas (RN-05).
     *
     * @return 200, vacío si no hay ninguna; 403 si no es cliente
     */
    /** «Mis reservas» (RF-14): una lista con su página. En «proximas» siempre viene todo en la página 0. */
    public record MisReservasRespuesta(List<ReservaDetalleRespuesta> reservas, int pagina, boolean hayMas) {
    }

    /**
     * Las reservas del cliente (RF-14).
     *
     * @param vista  {@code proximas}: las vigentes, de la más cercana a la más lejana;
     *               {@code historial}: las cerradas, de la más reciente a la más antigua, por páginas
     * @param pagina solo para el historial; empieza en 0
     * @return 200; 400 {@code RESERVA_INVALIDA} si la vista no existe o la página es negativa; 403 si no
     *         es cliente
     */
    @GetMapping("/mias")
    @PreAuthorize("hasRole('CLIENTE')")
    public MisReservasRespuesta mias(@RequestParam(defaultValue = "proximas") String vista,
                                     @RequestParam(defaultValue = "0") int pagina, Authentication sesion) {
        return switch (vista) {
            case "proximas" -> new MisReservasRespuesta(
                    consultar.proximas(usuario(sesion)).stream().map(ReservaController::aDetalle).toList(), 0, false);
            case "historial" -> {
                ConsultarReservasUseCase.PaginaDetalles parte = consultar.historial(usuario(sesion), pagina);
                yield new MisReservasRespuesta(parte.reservas().stream().map(ReservaController::aDetalle).toList(),
                        parte.pagina(), parte.hayMas());
            }
            default -> throw ReservaInvalidaException.datos("La vista debe ser «proximas» o «historial».");
        };
    }

    @GetMapping("/en-curso")
    @PreAuthorize("hasRole('CLIENTE')")
    public List<ReservaDetalleRespuesta> enCurso(Authentication sesion) {
        return consultar.enCurso(usuario(sesion)).stream().map(ReservaController::aDetalle).toList();
    }

    /**
     * @return 200 con la reserva y los datos bancarios; 404 {@code RESERVA_NO_ENCONTRADA} si no existe
     *         o, para un cliente, si es de otro
     */
    @GetMapping("/{id}")
    public ReservaDetalleRespuesta detalle(@PathVariable Long id, Authentication sesion) {
        return aDetalle(consultar.detalle(id, usuario(sesion), esAdministrador(sesion)));
    }

    private static ReservaDetalleRespuesta aDetalle(ReservaDetalle d) {
        Reserva r = d.reserva();
        Complejo c = d.complejo();
        return new ReservaDetalleRespuesta(r.getId(), r.getCanchaId(), d.cancha(), r.getFecha(),
                texto(r.getMinutoInicio()), texto(r.getMinutoFin()), r.getEstado(), r.getMetodoPago(), r.getTotal(),
                r.getVenceComprobanteEn(), r.getMotivoRechazo(),
                new DatosBancarios(c.banco(), c.tipoCuenta(), c.numeroCuenta(), c.titularCuenta()),
                d.cancelable(), d.cancelableHasta(), d.saldoAlCancelar(), r.getSaldoAplicado(), r.montoAPagar());
    }

    /** El id del usuario es el {@code sub} del JWT. */
    private static Long usuario(Authentication sesion) {
        return Long.valueOf(sesion.getName());
    }

    private static boolean esAdministrador(Authentication sesion) {
        return sesion.getAuthorities().stream().anyMatch(a -> ROL_ADMINISTRADOR.equals(a.getAuthority()));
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
