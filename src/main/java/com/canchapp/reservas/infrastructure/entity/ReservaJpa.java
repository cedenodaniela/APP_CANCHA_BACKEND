package com.canchapp.reservas.infrastructure.entity;

import com.canchapp.reservas.domain.EstadoReserva;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

/** Repositorio Spring Data de {@link ReservaEntity}. */
public interface ReservaJpa extends JpaRepository<ReservaEntity, Long> {

    long countByCanchaIdAndEstadoInAndFechaGreaterThanEqual(Long canchaId, Collection<EstadoReserva> estados,
                                                            LocalDate desde);

    List<ReservaEntity> findByEstado(EstadoReserva estado);

    List<ReservaEntity> findByClienteIdAndEstadoOrderByVenceComprobanteAsc(Long clienteId, EstadoReserva estado);
}
