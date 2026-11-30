package com.canchapp.shared.domain.imagenes;

/**
 * Lo que se acepta de una imagen subida desde la app: JPG o PNG de hasta 5 MB (AGENTS.md §6). Lo
 * usan las fotos de las canchas (RF-04) y los comprobantes de transferencia (RF-08).
 * <p>
 * Revisa la firma de los bytes, no la extensión ni el tipo que declara el cliente.
 */
public final class ValidadorImagen {

    /** Límite de las imágenes de la app (AGENTS.md §6). */
    public static final int BYTES_MAXIMOS = 5 * 1024 * 1024;

    private static final byte[] FIRMA_PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};

    private ValidadorImagen() {
    }

    /** @throws ImagenInvalidaException si está vacía, pasa de 5 MB o no es JPG ni PNG */
    public static void validar(byte[] imagen) {
        if (imagen == null || imagen.length == 0) {
            throw new ImagenInvalidaException("Adjunta la imagen.");
        }
        if (imagen.length > BYTES_MAXIMOS) {
            throw new ImagenInvalidaException("La imagen debe pesar como máximo 5 MB.");
        }
        if (!esJpg(imagen) && !esPng(imagen)) {
            throw new ImagenInvalidaException("La imagen debe ser JPG o PNG.");
        }
    }

    private static boolean esJpg(byte[] b) {
        return b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
    }

    private static boolean esPng(byte[] b) {
        if (b.length < FIRMA_PNG.length) {
            return false;
        }
        for (int i = 0; i < FIRMA_PNG.length; i++) {
            if (b[i] != FIRMA_PNG[i]) {
                return false;
            }
        }
        return true;
    }
}
