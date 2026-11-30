package com.canchapp.notificaciones.domain;

/**
 * Puerto para avisar a un usuario (RF-09, RF-13, RF-16).
 * <p>
 * Hoy el adaptador solo guarda el aviso en la base de datos. Con RF-16 (iteración 4) además lo envía
 * por push con Firebase Cloud Messaging; los casos de uso que avisan no cambian.
 */
public interface Notificador {

    void notificar(Aviso aviso);

    /**
     * Avisa solo si esa reserva todavía no tiene un aviso de ese tipo. Lo usan las tareas de cada
     * minuto (RF-13), que deben ser idempotentes: correr dos veces no repite el aviso.
     *
     * @return {@code true} si se avisó ahora; {@code false} si ya se había avisado
     */
    boolean notificarUnaVez(Aviso aviso);
}
