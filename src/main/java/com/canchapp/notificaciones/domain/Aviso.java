package com.canchapp.notificaciones.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * Un aviso para un usuario: «Tu pago fue aprobado», «Tu comprobante fue rechazado»… (RF-09, RF-16).
 *
 * @param reservaId la reserva de la que habla, o {@code null} si no es de una reserva
 */
public record Aviso(Long usuarioId, Long reservaId, TipoAviso tipo, String titulo, String mensaje, Instant creadoEn) {

    public Aviso {
        Objects.requireNonNull(usuarioId, "usuarioId");
        Objects.requireNonNull(tipo, "tipo");
        Objects.requireNonNull(titulo, "titulo");
        Objects.requireNonNull(mensaje, "mensaje");
        Objects.requireNonNull(creadoEn, "creadoEn");
    }
}
