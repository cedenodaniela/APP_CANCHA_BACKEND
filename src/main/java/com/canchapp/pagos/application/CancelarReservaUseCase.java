package com.canchapp.pagos.application;

import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.pagos.domain.SaldoRepository;
import com.canchapp.pagos.domain.TipoMovimientoSaldo;
import com.canchapp.reservas.application.TextosAviso;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaEnVerificacionException;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaNoEncontradaException;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.shared.domain.Transacciones;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Cancelación de una reserva por su cliente (RF-12).
 * <p>
 * Hasta {@code horasPlazoCancelacion} antes del inicio, la reserva se cancela, el horario se libera y lo
 * pagado pasa a saldo a favor (RN-09); nunca se devuelve dinero (RN-10). Cancelar y acreditar van en una
 * sola transacción: o pasan las dos cosas o ninguna.
 * <p>
 * Una reserva {@code EN_VERIFICACION} no se cancela (RN-11): se marca para que el administrador la revise
 * primero, se le avisa y el cliente recibe {@code RESERVA_EN_VERIFICACION}.
 *
 * @see "RN-09 · cancelación hasta 3 h antes; lo pagado pasa a saldo a favor"
 * @see "RN-10 · no hay reembolsos en dinero"
 * @see "RN-11 · una reserva en verificación no se cancela y se alerta al administrador"
 */
public class CancelarReservaUseCase {

    /** La reserva cancelada, cuánto se acreditó y el saldo que quedó. */
    public record Cancelacion(Reserva reserva, BigDecimal saldoAcreditado, BigDecimal saldoActual) {
    }

    private final ReservaRepository reservas;
    private final SaldoRepository saldos;
    private final ConfiguracionRepository configuracion;
    private final UsuarioRepository usuarios;
    private final Notificador notificador;
    private final Transacciones transacciones;
    private final Clock reloj;

    public CancelarReservaUseCase(ReservaRepository reservas, SaldoRepository saldos, ConfiguracionRepository configuracion,
                                  UsuarioRepository usuarios, Notificador notificador, Transacciones transacciones,
                                  Clock reloj) {
        this.reservas = reservas;
        this.saldos = saldos;
        this.configuracion = configuracion;
        this.usuarios = usuarios;
        this.notificador = notificador;
        this.transacciones = transacciones;
        this.reloj = reloj;
    }

    /**
     * @throws ReservaNoEncontradaException   si no existe o es de otro cliente
     * @throws ReservaEnVerificacionException si el comprobante está en verificación (RN-11)
     * @throws ReservaInvalidaException       {@code FUERA_DE_PLAZO} si faltan menos de
     *                                        {@code horasPlazoCancelacion} horas (RN-09), o
     *                                        {@code TRANSICION_INVALIDA} si ya está cerrada
     */
    public Cancelacion ejecutar(Long reservaId, Long clienteId) {
        Reserva reserva = reservas.buscar(reservaId)
                .filter(r -> Objects.equals(r.getClienteId(), clienteId))
                .orElseThrow(ReservaNoEncontradaException::new);
        Instant ahora = reloj.instant();

        if (reserva.getEstado() == EstadoReserva.EN_VERIFICACION) {
            alertarAdministradores(reserva, ahora);
            throw new ReservaEnVerificacionException();
        }

        Reserva cancelada = reserva.cancelar(ahora, configuracion.obtener().politica().horasPlazoCancelacion());
        BigDecimal aSaldo = reserva.montoQueVuelveAlCancelar();
        return transacciones.enTransaccion(() -> {
            Reserva guardada = reservas.guardar(cancelada);
            BigDecimal saldo = aSaldo.signum() > 0
                    ? saldos.acreditar(clienteId, guardada.getId(), TipoMovimientoSaldo.CANCELACION, aSaldo, ahora)
                    : saldos.saldoDe(clienteId);
            avisarCancelacion(guardada, aSaldo, saldo, ahora);
            return new Cancelacion(guardada, aSaldo, saldo);
        });
    }

    /**
     * El administrador cancela la reserva de un cliente desde la agenda del panel (RF-19), con las mismas
     * reglas que el cliente (RF-12): hasta {@code horasPlazoCancelacion} antes, lo pagado pasa al saldo a
     * favor del cliente y nunca se devuelve dinero. Una reserva {@code EN_VERIFICACION} no se cancela: el
     * administrador primero aprueba o rechaza su comprobante (RN-11).
     *
     * @throws ReservaNoEncontradaException   si no existe
     * @throws ReservaEnVerificacionException si el comprobante está en verificación (RN-11)
     * @throws ReservaInvalidaException       {@code FUERA_DE_PLAZO} (RN-09) o {@code TRANSICION_INVALIDA}
     * @see "RF-19: el panel permite cancelar cuando RF-12 lo permite"
     */
    public Cancelacion ejecutarComoAdministrador(Long reservaId) {
        Reserva reserva = reservas.buscar(reservaId).orElseThrow(ReservaNoEncontradaException::new);
        if (reserva.getEstado() == EstadoReserva.EN_VERIFICACION) {
            throw ReservaEnVerificacionException.paraAdministrador();
        }
        Instant ahora = reloj.instant();
        Reserva cancelada = reserva.cancelar(ahora, configuracion.obtener().politica().horasPlazoCancelacion());
        BigDecimal aSaldo = reserva.montoQueVuelveAlCancelar();
        Long clienteId = reserva.getClienteId();
        return transacciones.enTransaccion(() -> {
            Reserva guardada = reservas.guardar(cancelada);
            BigDecimal saldo = aSaldo.signum() > 0
                    ? saldos.acreditar(clienteId, guardada.getId(), TipoMovimientoSaldo.CANCELACION, aSaldo, ahora)
                    : saldos.saldoDe(clienteId);
            avisarCancelacionDelComplejo(guardada, aSaldo, saldo, ahora);
            return new Cancelacion(guardada, aSaldo, saldo);
        });
    }

    /** RF-16: el cliente se entera de que el complejo canceló su reserva y de cuánto saldo recibió. */
    private void avisarCancelacionDelComplejo(Reserva cancelada, BigDecimal aSaldo, BigDecimal saldo, Instant ahora) {
        String mensaje = "El complejo canceló tu reserva del " + TextosAviso.horario(cancelada) + ".";
        if (aSaldo.signum() > 0) {
            mensaje += " Se agregaron $" + aSaldo.toPlainString() + " a tu saldo a favor. Tu saldo es $"
                    + saldo.toPlainString() + ".";
        }
        notificador.notificar(new Aviso(cancelada.getClienteId(), cancelada.getId(), TipoAviso.RESERVA_CANCELADA,
                "Reserva cancelada", mensaje, ahora));
    }

    /** RF-16: al cliente, el saldo que se le agregó; al administrador, que el horario quedó libre. */
    private void avisarCancelacion(Reserva cancelada, BigDecimal aSaldo, BigDecimal saldo, Instant ahora) {
        String horario = TextosAviso.horario(cancelada);
        if (aSaldo.signum() > 0) {
            notificador.notificar(new Aviso(cancelada.getClienteId(), cancelada.getId(), TipoAviso.SALDO_AGREGADO,
                    "Saldo a favor agregado", "Se agregaron $" + aSaldo.toPlainString()
                    + " a tu saldo a favor por cancelar la reserva del " + horario + ". Tu saldo es $"
                    + saldo.toPlainString() + ".", ahora));
        }
        notificador.notificarAdministradores(cancelada.getId(), TipoAviso.RESERVA_CANCELADA, "Reserva cancelada",
                "Un cliente canceló la reserva del " + horario + ". El horario quedó libre.", ahora);
    }

    /**
     * Marca la reserva y avisa a cada administrador, una sola vez aunque el cliente lo intente varias
     * veces (RN-11).
     */
    private void alertarAdministradores(Reserva reserva, Instant ahora) {
        if (reserva.isCancelacionSolicitada()) {
            return;
        }
        reservas.guardar(reserva.solicitarCancelacion());
        String mensaje = "Un cliente quiere cancelar la reserva del " + reserva.getFecha() + " de "
                + new HoraDelDia(reserva.getMinutoInicio()).texto() + " a " + new HoraDelDia(reserva.getMinutoFin()).texto()
                + ", pero su comprobante está en verificación. Revísalo primero.";
        for (Usuario admin : usuarios.findAdministradoresActivos()) {
            notificador.notificar(new Aviso(admin.getId(), reserva.getId(), TipoAviso.ALERTA_CANCELACION,
                    "Cancelación en espera", mensaje, ahora));
        }
    }
}
