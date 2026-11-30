package com.canchapp.pagos.web;

import com.canchapp.pagos.application.ObtenerComprobanteUseCase;
import com.canchapp.pagos.application.SubirComprobanteUseCase;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.Reserva;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * Comprobante de la transferencia de una reserva (RF-08).
 * <p>
 * El cliente lo sube en JPG o PNG de hasta 5 MB y se guarda en WebP. La imagen solo la ven el dueño
 * de la reserva y el administrador, por este endpoint autenticado (RNF-03).
 */
@RestController
@RequestMapping("/api/v1/reservas/{id}/comprobante")
public class ComprobanteController {

    private static final MediaType WEBP = MediaType.parseMediaType("image/webp");
    private static final String ROL_ADMINISTRADOR = "ROLE_ADMINISTRADOR";

    /** El estado de la reserva después de subir el comprobante. */
    public record ComprobanteRespuesta(Long reservaId, EstadoReserva estado) {
    }

    private final SubirComprobanteUseCase subir;
    private final ObtenerComprobanteUseCase obtener;

    public ComprobanteController(SubirComprobanteUseCase subir, ObtenerComprobanteUseCase obtener) {
        this.subir = subir;
        this.obtener = obtener;
    }

    /**
     * @param comprobante la parte {@code comprobante} del formulario multipart
     * @return 200 con la reserva {@code EN_VERIFICACION}; 400 {@code IMAGEN_INVALIDA}; 404
     *         {@code RESERVA_NO_ENCONTRADA} si no es suya; 409 {@code PLAZO_VENCIDO} si ya pasó el
     *         tiempo (el horario queda libre) o {@code TRANSICION_INVALIDA} si no espera comprobante
     */
    @PutMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('CLIENTE')")
    public ComprobanteRespuesta subir(@PathVariable Long id, @RequestPart("comprobante") MultipartFile comprobante,
                                      Authentication sesion) throws IOException {
        Reserva reserva = subir.ejecutar(id, Long.valueOf(sesion.getName()), comprobante.getBytes());
        return new ComprobanteRespuesta(reserva.getId(), reserva.getEstado());
    }

    /**
     * @return 200 con la imagen WebP; 404 si la reserva no existe, es de otro cliente o no tiene
     *         comprobante
     */
    @GetMapping
    public ResponseEntity<byte[]> obtener(@PathVariable Long id, Authentication sesion) {
        boolean administrador = sesion.getAuthorities().stream()
                .anyMatch(a -> ROL_ADMINISTRADOR.equals(a.getAuthority()));
        byte[] imagen = obtener.ejecutar(id, Long.valueOf(sesion.getName()), administrador);
        // Es un dato privado: el celular puede guardarlo, pero no un proxy intermedio.
        return ResponseEntity.ok().contentType(WEBP).cacheControl(CacheControl.noStore()).body(imagen);
    }
}
