package com.canchapp.notificaciones.infrastructure;

import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.DispositivoRepository;
import com.canchapp.notificaciones.domain.EnviadorPush;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Envía un aviso por push sin frenar ni poner en riesgo la operación que lo generó (RF-16).
 * <ul>
 *   <li>Espera a que la transacción se confirme: si se revierte, no se avisa de algo que no pasó.</li>
 *   <li>Envía en otro hilo: la respuesta al usuario no espera a Firebase.</li>
 *   <li>Si falla, solo se registra en el log: el aviso ya quedó guardado y se ve en «Avisos».</li>
 *   <li>Borra los tokens que Firebase da por inválidos.</li>
 * </ul>
 * Si el servidor no tiene Firebase configurado, no hace nada.
 */
@Component
public class DespachadorPush implements DisposableBean {

    private static final Logger LOG = LoggerFactory.getLogger(DespachadorPush.class);

    private final EnviadorPush enviador;
    private final DispositivoRepository dispositivos;
    private final ExecutorService hilo = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "canchapp-push");
        t.setDaemon(true);
        return t;
    });

    public DespachadorPush(EnviadorPush enviador, DispositivoRepository dispositivos) {
        this.enviador = enviador;
        this.dispositivos = dispositivos;
    }

    public void programar(Aviso aviso) {
        if (!enviador.activo()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    hilo.execute(() -> enviar(aviso));
                }
            });
        } else {
            hilo.execute(() -> enviar(aviso));
        }
    }

    void enviar(Aviso aviso) {
        try {
            List<String> tokens = dispositivos.tokensDe(aviso.usuarioId());
            if (tokens.isEmpty()) {
                return;
            }
            Set<String> invalidos = enviador.enviar(tokens, aviso);
            dispositivos.eliminarTokens(invalidos);
        } catch (RuntimeException e) {
            LOG.warn("No se pudo enviar el push del aviso {} al usuario {}: {}", aviso.tipo(), aviso.usuarioId(),
                    e.getMessage());
        }
    }

    @Override
    public void destroy() {
        hilo.shutdown();
    }
}
