package com.canchapp.canchas.application;

import com.canchapp.shared.domain.imagenes.AlmacenamientoImagenes;
import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaNoEncontradaException;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.shared.domain.imagenes.ConvertidorWebp;
import com.canchapp.shared.domain.imagenes.ImagenInvalidaException;
import com.canchapp.shared.domain.imagenes.ValidadorImagen;

import java.time.Clock;

/**
 * Sube o reemplaza la foto de una cancha (RF-04): se acepta JPG o PNG de hasta 5 MB y se guarda
 * convertida a WebP. La foto anterior se borra después de guardar la nueva.
 *
 * @see "RF-04: la foto se sube en JPG o PNG y se guarda convertida a WebP"
 */
public class SubirFotoCanchaUseCase {

    /** Límite de las fotos de la app (AGENTS.md §6). */
    public static final int BYTES_MAXIMOS = ValidadorImagen.BYTES_MAXIMOS;

    private final CanchaRepository canchas;
    private final ConvertidorWebp convertidor;
    private final AlmacenamientoImagenes almacenamiento;
    private final Clock reloj;

    public SubirFotoCanchaUseCase(CanchaRepository canchas, ConvertidorWebp convertidor,
                                  AlmacenamientoImagenes almacenamiento, Clock reloj) {
        this.canchas = canchas;
        this.convertidor = convertidor;
        this.almacenamiento = almacenamiento;
        this.reloj = reloj;
    }

    /**
     * @throws CanchaNoEncontradaException si la cancha no existe
     * @throws ImagenInvalidaException si no es JPG ni PNG, está vacía o pasa de 5 MB
     */
    public Cancha ejecutar(Long id, byte[] imagen) {
        Cancha actual = canchas.findById(id).orElseThrow(CanchaNoEncontradaException::new);
        validar(imagen);

        String clave = almacenamiento.guardar(convertidor.convertir(imagen));
        Cancha conFoto = canchas.save(actual.conFoto(clave, reloj.instant()));
        if (actual.tieneFoto()) {
            almacenamiento.eliminar(actual.getClaveFoto());
        }
        return conFoto;
    }

    /** @see ValidadorImagen#validar */
    static void validar(byte[] imagen) {
        ValidadorImagen.validar(imagen);
    }
}
