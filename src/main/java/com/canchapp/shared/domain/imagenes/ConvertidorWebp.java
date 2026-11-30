package com.canchapp.shared.domain.imagenes;

/** Puerto que convierte una imagen JPG o PNG a WebP (RF-04, RF-08). */
public interface ConvertidorWebp {

    /** @throws ImagenInvalidaException si los bytes no se pueden leer como imagen */
    byte[] convertir(byte[] imagen);
}
