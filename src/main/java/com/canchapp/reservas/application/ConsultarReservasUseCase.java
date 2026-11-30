package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.configuracion.domain.Complejo;
import com.canchapp.configuracion.domain.ConfiguracionComplejo;
import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.PaginaReservas;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaNoEncontradaException;
import com.canchapp.reservas.domain.ReservaRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Consulta de reservas para pagar por transferencia (RF-08).
 * <p>
 * {@link #detalle} devuelve una reserva con lo que la pantalla de pago necesita: el nombre de la
 * cancha y los datos bancarios del complejo (RF-03). {@link #enCurso} devuelve las reservas del
 * cliente que todavía esperan su comprobante, para que pueda volver a pagarlas si cerró la app.
 * <p>
 * {@link #proximas} y {@link #historial} son «Mis reservas» (RF-14): las vigentes, de la más cercana a la
 * más lejana, y las cerradas, de la más reciente a la más antigua y por páginas.
 * <p>
 * Una reserva cuyo plazo para el comprobante ya pasó se expira al consultarla (RN-05): así el
 * cliente nunca ve un contador en negativo. La tarea programada de RF-13 hará lo mismo cada minuto;
 * expirar es idempotente, así que las dos no chocan.
 *
 * @see "RN-05 · minutos para subir el comprobante"
 */
public class ConsultarReservasUseCase {

    /**
     * Una reserva con el nombre de su cancha, los datos bancarios para transferir y si se puede cancelar
     * (RF-12): hasta cuándo y cuánto volvería al saldo. La app no calcula el plazo ni el monto.
     */
    public record ReservaDetalle(Reserva reserva, String cancha, Complejo complejo, boolean cancelable,
                                 Instant cancelableHasta, BigDecimal saldoAlCancelar) {
    }

    /** Una página del historial (RF-14). */
    public record PaginaDetalles(List<ReservaDetalle> reservas, int pagina, boolean hayMas) {
    }

    /** Reservas por página del historial: suficientes para llenar la pantalla del celular. */
    public static final int TAMANO_PAGINA = 20;

    private final ReservaRepository reservas;
    private final CanchaRepository canchas;
    private final ConfiguracionRepository configuracion;
    private final Clock reloj;

    public ConsultarReservasUseCase(ReservaRepository reservas, CanchaRepository canchas,
                                    ConfiguracionRepository configuracion, Clock reloj) {
        this.reservas = reservas;
        this.canchas = canchas;
        this.configuracion = configuracion;
        this.reloj = reloj;
    }

    /**
     * @param usuarioId     quien la pide
     * @param administrador el administrador ve cualquier reserva; el cliente, solo las suyas
     * @throws ReservaNoEncontradaException si no existe o es de otro cliente
     */
    public ReservaDetalle detalle(Long id, Long usuarioId, boolean administrador) {
        Reserva reserva = reservas.buscar(id)
                .filter(r -> administrador || Objects.equals(r.getClienteId(), usuarioId))
                .orElseThrow(ReservaNoEncontradaException::new);
        return conDatos(alDia(reserva, reloj.instant()));
    }

    /** Las reservas del cliente que todavía pueden recibir su comprobante, de la más urgente a la menos. */
    public List<ReservaDetalle> enCurso(Long clienteId) {
        Instant ahora = reloj.instant();
        return reservas.buscarPendientesDeComprobante(clienteId).stream()
                .map(r -> alDia(r, ahora))
                // Las que acaban de expirar ya no ocupan el horario: no se muestran.
                .filter(Reserva::bloqueaHorario)
                .map(this::conDatos)
                .toList();
    }

    /**
     * Las reservas vigentes del cliente (pendientes de comprobante, en verificación, confirmadas y
     * pagadas), de la que empieza antes a la que empieza después (RF-14). Una pendiente que acaba de
     * vencer se expira y pasa al historial.
     */
    public List<ReservaDetalle> proximas(Long clienteId) {
        Instant ahora = reloj.instant();
        return reservas.buscarDeCliente(clienteId, EstadoReserva.activos()).stream()
                .map(r -> alDia(r, ahora))
                .filter(Reserva::bloqueaHorario)
                .map(this::conDatos)
                .toList();
    }

    /** Página del historial del cliente: sus reservas cerradas, de la más reciente a la más antigua (RF-14). */
    public PaginaDetalles historial(Long clienteId, int pagina) {
        if (pagina < 0) {
            throw ReservaInvalidaException.datos("La página no puede ser negativa.");
        }
        PaginaReservas parte = reservas.buscarPaginaDeCliente(clienteId, EstadoReserva.cerrados(), pagina,
                TAMANO_PAGINA);
        return new PaginaDetalles(parte.reservas().stream().map(this::conDatos).toList(), parte.pagina(),
                parte.hayMas());
    }

    /** Si el plazo del comprobante ya pasó, la reserva se expira y se guarda antes de mostrarla (RN-05). */
    private Reserva alDia(Reserva reserva, Instant ahora) {
        return reserva.plazoComprobanteVencido(ahora) ? reservas.guardar(reserva.expirar(ahora)) : reserva;
    }

    private ReservaDetalle conDatos(Reserva reserva) {
        String cancha = canchas.findById(reserva.getCanchaId()).map(Cancha::getNombre).orElse("");
        ConfiguracionComplejo config = configuracion.obtener();
        int horas = config.politica().horasPlazoCancelacion();
        boolean cancelable = reserva.sePuedeCancelar(reloj.instant(), horas);
        return new ReservaDetalle(reserva, cancha, config.complejo(), cancelable,
                cancelable ? reserva.limiteCancelacion(horas) : null,
                cancelable ? reserva.montoQueVuelveAlCancelar() : null);
    }
}
