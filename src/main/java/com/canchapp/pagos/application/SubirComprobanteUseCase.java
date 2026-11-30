package com.canchapp.pagos.application;

import com.canchapp.pagos.domain.Comprobante;
import com.canchapp.pagos.domain.ComprobanteRepository;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaNoEncontradaException;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.shared.domain.imagenes.AlmacenamientoImagenes;
import com.canchapp.shared.domain.imagenes.ConvertidorWebp;
import com.canchapp.shared.domain.imagenes.ImagenInvalidaException;
import com.canchapp.shared.domain.imagenes.ValidadorImagen;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Subir el comprobante de una transferencia (RF-08).
 * <p>
 * Acepta JPG o PNG de hasta 5 MB, lo guarda en WebP y pasa la reserva a {@code EN_VERIFICACION}:
 * desde ese momento el contador de RN-05 se detiene y la reserva espera al administrador (RF-09).
 * <p>
 * Si el plazo ya pasó, la reserva se expira, el horario se libera y el cliente recibe
 * {@code PLAZO_VENCIDO}. Solo el dueño de la reserva puede subir su comprobante.
 *
 * @see "RN-05 · minutos para subir el comprobante; el contador se detiene al subirlo"
 */
public class SubirComprobanteUseCase {

    private final ReservaRepository reservas;
    private final ComprobanteRepository comprobantes;
    private final ConvertidorWebp convertidor;
    private final AlmacenamientoImagenes almacenamiento;
    private final Clock reloj;

    public SubirComprobanteUseCase(ReservaRepository reservas, ComprobanteRepository comprobantes,
                                   ConvertidorWebp convertidor, AlmacenamientoImagenes almacenamiento, Clock reloj) {
        this.reservas = reservas;
        this.comprobantes = comprobantes;
        this.convertidor = convertidor;
        this.almacenamiento = almacenamiento;
        this.reloj = reloj;
    }

    /**
     * @return la reserva en {@code EN_VERIFICACION}
     * @throws ReservaNoEncontradaException si no existe o es de otro cliente
     * @throws ImagenInvalidaException      si no es JPG ni PNG, está vacía o pasa de 5 MB
     * @throws ReservaInvalidaException     {@code PLAZO_VENCIDO} si ya pasó el plazo;
     *                                      {@code TRANSICION_INVALIDA} si no espera comprobante
     */
    public Reserva ejecutar(Long reservaId, Long clienteId, byte[] imagen) {
        Reserva reserva = reservas.buscar(reservaId)
                .filter(r -> Objects.equals(r.getClienteId(), clienteId))
                .orElseThrow(ReservaNoEncontradaException::new);
        ValidadorImagen.validar(imagen);

        Instant ahora = reloj.instant();
        if (reserva.plazoComprobanteVencido(ahora)) {
            // Se libera el horario antes de avisar: el cliente ya no puede pagar esta reserva.
            reservas.guardar(reserva.expirar(ahora));
        }
        Reserva enVerificacion = reserva.subirComprobante(ahora);

        String clave = almacenamiento.guardar(convertidor.convertir(imagen));
        try {
            comprobantes.guardar(Comprobante.nuevo(reservaId, clave, ahora));
            return reservas.guardar(enVerificacion);
        } catch (RuntimeException e) {
            almacenamiento.eliminar(clave);
            throw e;
        }
    }
}
