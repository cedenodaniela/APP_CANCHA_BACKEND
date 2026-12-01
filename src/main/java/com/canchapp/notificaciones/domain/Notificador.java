package com.canchapp.notificaciones.domain;

import java.time.Instant;

/**
 * Puerto para avisar a un usuario (RF-09, RF-13, RF-16).
 * <p>
 * El aviso se guarda para la pantalla «Avisos» y, si el servidor tiene Firebase configurado, también se
 * envía por push a los celulares del usuario. Los casos de uso que avisan no saben cómo se entrega.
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

    /**
     * Avisa a cada administrador activo: nueva reserva, comprobante por verificar, cancelación (RF-16).
     *
     * @param reservaId la reserva de la que habla, o {@code null}
     */
    void notificarAdministradores(Long reservaId, TipoAviso tipo, String titulo, String mensaje, Instant creadoEn);
}
