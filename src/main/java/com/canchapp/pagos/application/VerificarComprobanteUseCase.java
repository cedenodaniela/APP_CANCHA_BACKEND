package com.canchapp.pagos.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaModificadaException;
import com.canchapp.reservas.domain.ReservaNoEncontradaException;
import com.canchapp.reservas.domain.ReservaRepository;

import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Verificación de comprobantes por el administrador (RF-09).
 * <p>
 * Aprobar deja la reserva {@code PAGADA}. Rechazar exige un motivo, la deja {@code RECHAZADA} y libera
 * el horario (RN-06). En los dos casos se avisa al cliente por el {@link Notificador}.
 * <p>
 * Si otro administrador revisó la misma reserva un instante antes, el cambio no se aplica: la
 * transición ya no es válida o la versión guardada cambió ({@link ReservaModificadaException}).
 *
 * @see "RN-06 · comprobante rechazado: reserva RECHAZADA, horario liberado y motivo obligatorio"
 */
public class VerificarComprobanteUseCase {

    private static final Locale LOCALE_EC = Locale.forLanguageTag("es-EC");
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", LOCALE_EC);

    private final ReservaRepository reservas;
    private final CanchaRepository canchas;
    private final Notificador notificador;
    private final Clock reloj;

    public VerificarComprobanteUseCase(ReservaRepository reservas, CanchaRepository canchas, Notificador notificador,
                                       Clock reloj) {
        this.reservas = reservas;
        this.canchas = canchas;
        this.notificador = notificador;
        this.reloj = reloj;
    }

    /**
     * EN_VERIFICACION → PAGADA.
     *
     * @throws ReservaNoEncontradaException si no existe
     * @throws ReservaInvalidaException     {@code TRANSICION_INVALIDA} si no está en verificación
     * @throws ReservaModificadaException   si otra persona la cambió mientras tanto
     */
    public Reserva aprobar(Long reservaId) {
        Reserva pagada = reservas.guardar(buscar(reservaId).aprobarComprobante());
        notificador.notificar(new Aviso(pagada.getClienteId(), pagada.getId(), TipoAviso.PAGO_APROBADO,
                "Pago aprobado",
                "Tu pago de $" + pagada.getTotal() + " para " + descripcion(pagada) + " fue aprobado. ¡Te esperamos!",
                reloj.instant()));
        return pagada;
    }

    /**
     * EN_VERIFICACION → RECHAZADA, con motivo. El horario queda libre para otros clientes (RN-06).
     *
     * @throws ReservaInvalidaException si falta el motivo, pasa de 300 caracteres o la reserva no está
     *                                  en verificación
     * @see #aprobar
     */
    public Reserva rechazar(Long reservaId, String motivo) {
        Reserva rechazada = reservas.guardar(buscar(reservaId).rechazarComprobante(motivo));
        notificador.notificar(new Aviso(rechazada.getClienteId(), rechazada.getId(), TipoAviso.COMPROBANTE_RECHAZADO,
                "Comprobante rechazado",
                "Tu comprobante para " + descripcion(rechazada) + " fue rechazado: " + rechazada.getMotivoRechazo()
                        + ". El horario quedó libre; puedes hacer una nueva reserva.",
                reloj.instant()));
        return rechazada;
    }

    private Reserva buscar(Long reservaId) {
        return reservas.buscar(reservaId).orElseThrow(ReservaNoEncontradaException::new);
    }

    /** «Cancha 1 el domingo 29 de noviembre de 18:00 a 19:00». */
    private String descripcion(Reserva r) {
        String cancha = canchas.findById(r.getCanchaId()).map(Cancha::getNombre).orElse("tu cancha");
        return cancha + " el " + r.getFecha().format(FORMATO_FECHA) + " de " + new HoraDelDia(r.getMinutoInicio()).texto()
                + " a " + new HoraDelDia(r.getMinutoFin()).texto();
    }
}
