package com.canchapp.reservas.infrastructure;

import com.canchapp.reservas.application.AvisarExpiracionUseCase;
import com.canchapp.reservas.application.CerrarEfectivoVencidoUseCase;
import com.canchapp.reservas.application.CompletarReservasUseCase;
import com.canchapp.reservas.application.ExpirarReservasUseCase;
import com.canchapp.reservas.application.RecordarPartidoUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.function.IntSupplier;

/**
 * Corre los cinco procesos automáticos de RF-13 al empezar cada minuto, en la zona del complejo:
 * expirar, avisar antes de expirar, recordar el partido, completar y dejar por cerrar el efectivo
 * vencido (AGENTS.md §5, DERCAS 0.8).
 * <p>
 * Todos son idempotentes, así que una ejecución repetida o atrasada no cambia el resultado. Un proceso
 * que falla no impide que corran los demás. Se apagan con {@code CANCHAPP_TAREAS=false} (las pruebas
 * los llaman a mano).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "canchapp.tareas.activas", havingValue = "true", matchIfMissing = true)
public class ProcesosAutomaticos {

    private static final Logger LOG = LoggerFactory.getLogger(ProcesosAutomaticos.class);

    private final ExpirarReservasUseCase expirar;
    private final AvisarExpiracionUseCase avisarExpiracion;
    private final RecordarPartidoUseCase recordarPartido;
    private final CompletarReservasUseCase completar;
    private final CerrarEfectivoVencidoUseCase cerrarEfectivo;

    public ProcesosAutomaticos(ExpirarReservasUseCase expirar, AvisarExpiracionUseCase avisarExpiracion,
                               RecordarPartidoUseCase recordarPartido, CompletarReservasUseCase completar,
                               CerrarEfectivoVencidoUseCase cerrarEfectivo) {
        this.expirar = expirar;
        this.avisarExpiracion = avisarExpiracion;
        this.recordarPartido = recordarPartido;
        this.completar = completar;
        this.cerrarEfectivo = cerrarEfectivo;
    }

    @Scheduled(cron = "0 * * * * *", zone = "America/Guayaquil")
    public void cadaMinuto() {
        correr("expirar reservas", expirar::ejecutar);
        correr("avisar antes de expirar", avisarExpiracion::ejecutar);
        correr("recordar partidos", recordarPartido::ejecutar);
        correr("completar reservas", completar::ejecutar);
        correr("dejar por cerrar el efectivo vencido", cerrarEfectivo::ejecutar);
    }

    private static void correr(String nombre, IntSupplier proceso) {
        try {
            int afectadas = proceso.getAsInt();
            if (afectadas > 0) {
                LOG.info("Proceso automático «{}»: {} reserva(s)", nombre, afectadas);
            }
        } catch (RuntimeException e) {
            LOG.error("Falló el proceso automático «{}»", nombre, e);
        }
    }
}
