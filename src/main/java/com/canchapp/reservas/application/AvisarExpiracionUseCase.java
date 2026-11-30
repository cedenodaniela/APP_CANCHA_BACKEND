package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Proceso automático 2 (RF-13): avisa al cliente cuando faltan {@code minutosAntes} minutos (5 por
 * defecto) para que venza el plazo de su comprobante.
 * <p>
 * Es idempotente: el aviso se guarda una sola vez por reserva, aunque la tarea corra cada minuto.
 */
public class AvisarExpiracionUseCase {

    private static final System.Logger LOG = System.getLogger(AvisarExpiracionUseCase.class.getName());
    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");

    private final ReservaRepository reservas;
    private final Notificador notificador;
    private final TextosAviso textos;
    private final Clock reloj;
    private final int minutosAntes;

    /** @param minutosAntes {@code canchapp.avisos.minutos-antes-de-expirar} */
    public AvisarExpiracionUseCase(ReservaRepository reservas, Notificador notificador, CanchaRepository canchas,
                                   Clock reloj, int minutosAntes) {
        this.reservas = reservas;
        this.notificador = notificador;
        this.textos = new TextosAviso(canchas);
        this.reloj = reloj;
        this.minutosAntes = minutosAntes;
    }

    /** @return cuántos avisos nuevos guardó en esta ejecución */
    public int ejecutar() {
        Instant ahora = reloj.instant();
        LocalDate hoy = LocalDate.ofInstant(ahora, ZONA);
        int avisados = 0;
        for (Reserva r : reservas.buscarPendientesQueVencenHasta(ahora.plus(Duration.ofMinutes(minutosAntes)))) {
            // Las ya vencidas son del proceso 1, no de este.
            if (r.plazoComprobanteVencido(ahora)) {
                continue;
            }
            try {
                long minutos = Math.max(1, Duration.between(ahora, r.getVenceComprobanteEn()).toSeconds() / 60);
                boolean avisado = notificador.notificarUnaVez(new Aviso(r.getClienteId(), r.getId(), TipoAviso.POR_EXPIRAR,
                        "Sube tu comprobante",
                        "Te " + (minutos == 1 ? "queda 1 minuto" : "quedan " + minutos + " minutos")
                                + " para subir el comprobante de " + textos.reserva(r, hoy)
                                + ". Si no lo subes, el horario se libera.",
                        ahora));
                if (avisado) {
                    avisados++;
                }
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "No se pudo avisar la reserva " + r.getId(), e);
            }
        }
        return avisados;
    }
}
