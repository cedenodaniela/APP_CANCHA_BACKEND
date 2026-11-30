package com.canchapp.pagos.application;

import com.canchapp.pagos.domain.ComprobanteNoEncontradoException;
import com.canchapp.pagos.domain.ComprobanteRepository;
import com.canchapp.reservas.domain.ReservaNoEncontradaException;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.shared.domain.imagenes.AlmacenamientoImagenes;

import java.util.Objects;

/**
 * Devuelve la imagen del comprobante de una reserva (RF-08). Solo la ven el dueño de la reserva y el
 * administrador, por un endpoint autenticado; nunca hay una URL pública (RNF-03).
 */
public class ObtenerComprobanteUseCase {

    private final ReservaRepository reservas;
    private final ComprobanteRepository comprobantes;
    private final AlmacenamientoImagenes almacenamiento;

    public ObtenerComprobanteUseCase(ReservaRepository reservas, ComprobanteRepository comprobantes,
                                     AlmacenamientoImagenes almacenamiento) {
        this.reservas = reservas;
        this.comprobantes = comprobantes;
        this.almacenamiento = almacenamiento;
    }

    /**
     * @return la imagen en WebP
     * @throws ReservaNoEncontradaException     si no existe o es de otro cliente
     * @throws ComprobanteNoEncontradoException si la reserva no tiene comprobante
     */
    public byte[] ejecutar(Long reservaId, Long usuarioId, boolean administrador) {
        reservas.buscar(reservaId)
                .filter(r -> administrador || Objects.equals(r.getClienteId(), usuarioId))
                .orElseThrow(ReservaNoEncontradaException::new);
        return comprobantes.buscarPorReserva(reservaId)
                .flatMap(c -> almacenamiento.leer(c.claveImagen()))
                .orElseThrow(ComprobanteNoEncontradoException::new);
    }
}
