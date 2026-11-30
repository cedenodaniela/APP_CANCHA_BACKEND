package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.reservas.domain.SaldoDeReservas;
import com.canchapp.shared.domain.Transacciones;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Proceso automático 1 (RF-13): expira las reservas {@code PENDIENTE_COMPROBANTE} cuyo plazo venció,
 * libera su horario, devuelve el saldo usado y avisa al cliente.
 * <p>
 * Es idempotente: una reserva expirada ya no sale en la consulta, y el aviso se guarda una sola vez.
 * Cada reserva se procesa por separado: si una falla (por ejemplo, el cliente subió su comprobante en
 * ese mismo instante y la versión cambió), se registra y se sigue con las demás.
 *
 * @see "RN-05 · minutos para subir el comprobante"
 */
public class ExpirarReservasUseCase {

    private static final System.Logger LOG = System.getLogger(ExpirarReservasUseCase.class.getName());
    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");

    private final ReservaRepository reservas;
    private final SaldoDeReservas saldo;
    private final Transacciones transacciones;
    private final Notificador notificador;
    private final TextosAviso textos;
    private final Clock reloj;

    public ExpirarReservasUseCase(ReservaRepository reservas, SaldoDeReservas saldo, Transacciones transacciones,
                                  Notificador notificador, CanchaRepository canchas, Clock reloj) {
        this.reservas = reservas;
        this.saldo = saldo;
        this.transacciones = transacciones;
        this.notificador = notificador;
        this.textos = new TextosAviso(canchas);
        this.reloj = reloj;
    }

    /** @return cuántas reservas expiró en esta ejecución */
    public int ejecutar() {
        Instant ahora = reloj.instant();
        LocalDate hoy = LocalDate.ofInstant(ahora, ZONA);
        int expiradas = 0;
        for (Reserva pendiente : reservas.buscarPendientesQueVencenHasta(ahora)) {
            try {
                // Expirar y devolver el saldo usado van juntos: o pasan las dos cosas o ninguna.
                Reserva expirada = transacciones.enTransaccion(() -> {
                    Reserva guardada = reservas.guardar(pendiente.expirar(ahora));
                    saldo.devolverUsado(guardada, ahora);
                    return guardada;
                });
                notificador.notificarUnaVez(new Aviso(expirada.getClienteId(), expirada.getId(), TipoAviso.RESERVA_EXPIRADA,
                        "Reserva expirada",
                        "Tu reserva de " + textos.reserva(expirada, hoy) + " expiró porque no llegó el comprobante a tiempo. "
                                + "El horario quedó libre; puedes reservar de nuevo.",
                        ahora));
                expiradas++;
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "No se pudo expirar la reserva " + pendiente.getId(), e);
            }
        }
        return expiradas;
    }
}
