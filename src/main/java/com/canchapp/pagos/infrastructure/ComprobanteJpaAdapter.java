package com.canchapp.pagos.infrastructure;

import com.canchapp.pagos.domain.Comprobante;
import com.canchapp.pagos.domain.ComprobanteRepository;
import com.canchapp.pagos.infrastructure.entity.ComprobanteEntity;
import com.canchapp.pagos.infrastructure.entity.ComprobanteJpa;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.shared.domain.ExcepcionNegocio;
import com.canchapp.shared.infrastructure.ConfiguracionTiempo;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

/** Implementación JPA de {@link ComprobanteRepository} (RF-08). */
@Repository
public class ComprobanteJpaAdapter implements ComprobanteRepository {

    private final ComprobanteJpa jpa;

    public ComprobanteJpaAdapter(ComprobanteJpa jpa) {
        this.jpa = jpa;
    }

    @Override
    public Comprobante guardar(Comprobante c) {
        ComprobanteEntity e = new ComprobanteEntity();
        e.setId(c.id());
        e.setReservaId(c.reservaId());
        e.setClaveImagen(c.claveImagen());
        e.setFechaSubida(LocalDateTime.ofInstant(c.subidoEn(), ConfiguracionTiempo.ZONA_COMPLEJO));
        try {
            return aDominio(jpa.saveAndFlush(e));
        } catch (DataIntegrityViolationException ex) {
            // uq_comprobante_reserva: el cliente envió dos comprobantes a la vez y el otro llegó primero.
            throw new ReservaInvalidaException("COMPROBANTE_REPETIDO", "Esta reserva ya tiene su comprobante.",
                    ExcepcionNegocio.Tipo.CONFLICTO);
        }
    }

    @Override
    public Optional<Comprobante> buscarPorReserva(Long reservaId) {
        return jpa.findByReservaId(reservaId).map(ComprobanteJpaAdapter::aDominio);
    }

    private static Comprobante aDominio(ComprobanteEntity e) {
        return new Comprobante(e.getId(), e.getReservaId(), e.getClaveImagen(),
                e.getFechaSubida().atZone(ConfiguracionTiempo.ZONA_COMPLEJO).toInstant());
    }
}
