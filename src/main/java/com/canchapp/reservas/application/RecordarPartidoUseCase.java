package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.Set;

/**
 * Proceso automático 3 (RF-13): recuerda el partido al cliente {@code horasAntes} horas antes (2 por
 * defecto). Aplica a las reservas que van a jugarse: {@code PAGADA} y, cuando exista el pago en
 * efectivo (RF-10), {@code CONFIRMADA}.
 * <p>
 * Es idempotente: el recordatorio se guarda una sola vez por reserva.
 */
public class RecordarPartidoUseCase {

    private static final System.Logger LOG = System.getLogger(RecordarPartidoUseCase.class.getName());
    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");
    private static final Set<EstadoReserva> QUE_SE_JUEGAN = EnumSet.of(EstadoReserva.PAGADA, EstadoReserva.CONFIRMADA);

    private final ReservaRepository reservas;
    private final Notificador notificador;
    private final TextosAviso textos;
    private final Clock reloj;
    private final int horasAntes;

    /** @param horasAntes {@code canchapp.avisos.horas-antes-del-partido} */
    public RecordarPartidoUseCase(ReservaRepository reservas, Notificador notificador, CanchaRepository canchas,
                                  Clock reloj, int horasAntes) {
        this.reservas = reservas;
        this.notificador = notificador;
        this.textos = new TextosAviso(canchas);
        this.reloj = reloj;
        this.horasAntes = horasAntes;
    }

    /** @return cuántos recordatorios nuevos guardó en esta ejecución */
    public int ejecutar() {
        Instant ahora = reloj.instant();
        Instant limite = ahora.plus(Duration.ofHours(horasAntes));
        LocalDate hoy = LocalDate.ofInstant(ahora, ZONA);
        int recordados = 0;
        // El límite puede caer en el día siguiente: se buscan las de hoy y las de la fecha del límite.
        for (Reserva r : reservas.buscarPorEstadosEntre(QUE_SE_JUEGAN, hoy, LocalDate.ofInstant(limite, ZONA))) {
            if (!r.inicio().isAfter(ahora) || r.inicio().isAfter(limite)) {
                continue;
            }
            try {
                boolean avisado = notificador.notificarUnaVez(new Aviso(r.getClienteId(), r.getId(),
                        TipoAviso.RECORDATORIO_PARTIDO, "Tu partido se acerca",
                        "Tu partido es " + TextosAviso.dia(r, hoy) + " a las " + TextosAviso.inicio(r) + " en la "
                                + textos.cancha(r) + ". ¡Te esperamos!",
                        ahora));
                if (avisado) {
                    recordados++;
                }
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "No se pudo recordar la reserva " + r.getId(), e);
            }
        }
        return recordados;
    }
}
