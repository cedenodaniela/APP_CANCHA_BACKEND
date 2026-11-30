package com.canchapp.pagos.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * Comprobante de una transferencia (RF-08): la imagen WebP que sube el cliente para que el
 * administrador verifique el pago (RF-09).
 *
 * @param claveImagen clave del archivo en el almacenamiento de imágenes; nunca una URL pública
 */
public record Comprobante(Long id, Long reservaId, String claveImagen, Instant subidoEn) {

    public Comprobante {
        Objects.requireNonNull(reservaId, "reservaId");
        Objects.requireNonNull(claveImagen, "claveImagen");
        Objects.requireNonNull(subidoEn, "subidoEn");
    }

    /** Un comprobante recién subido, sin id todavía. */
    public static Comprobante nuevo(Long reservaId, String claveImagen, Instant ahora) {
        return new Comprobante(null, reservaId, claveImagen, ahora);
    }
}
