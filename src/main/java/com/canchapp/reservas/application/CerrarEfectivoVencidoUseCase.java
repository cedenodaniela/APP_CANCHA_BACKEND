package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Proceso automático 5 (RF-13, DERCAS 0.8): pasa a {@code POR_CERRAR} las reservas en efectivo que
 * siguen {@code CONFIRMADA} cuando su horario ya terminó, y avisa a los administradores para que
 * registren el pago o la inasistencia (RF-10, RF-16). Sin esto quedaban confirmadas para siempre.
 * <p>
 * Incluye las de días anteriores, por si el servidor estuvo apagado. Es idempotente: una reserva por
 * cerrar ya no sale en la consulta, así que el aviso se envía una sola vez.
 */
public class CerrarEfectivoVencidoUseCase {

    private static final System.Logger LOG = System.getLogger(CerrarEfectivoVencidoUseCase.class.getName());
    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");

    private final ReservaRepository reservas;
    private final Notificador notificador;
    private final TextosAviso textos;
    private final Clock reloj;

    public CerrarEfectivoVencidoUseCase(ReservaRepository reservas, Notificador notificador, CanchaRepository canchas,
                                        Clock reloj) {
        this.reservas = reservas;
        this.notificador = notificador;
        this.textos = new TextosAviso(canchas);
        this.reloj = reloj;
    }

    /** @return cuántas reservas dejó por cerrar en esta ejecución */
    public int ejecutar() {
        Instant ahora = reloj.instant();
        int porCerrar = 0;
        for (Reserva r : reservas.buscarPorEstadoHasta(EstadoReserva.CONFIRMADA, LocalDate.ofInstant(ahora, ZONA))) {
            if (r.getMetodoPago() != MetodoPago.EFECTIVO || ahora.isBefore(r.fin())) {
                continue;
            }
            try {
                Reserva guardada = reservas.guardar(r.porCerrar(ahora));
                notificador.notificarAdministradores(guardada.getId(), TipoAviso.RESERVA_POR_CERRAR, "Reserva por cerrar",
                        textos.canchaYHorario(guardada) + " terminó sin pago en efectivo registrado. "
                                + "Registra el pago o marca «No asistió».", ahora);
                porCerrar++;
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "No se pudo dejar por cerrar la reserva " + r.getId(), e);
            }
        }
        return porCerrar;
    }
}
