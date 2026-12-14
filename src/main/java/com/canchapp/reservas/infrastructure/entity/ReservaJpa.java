package com.canchapp.reservas.infrastructure.entity;

import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/** Repositorio Spring Data de {@link ReservaEntity}. */
public interface ReservaJpa extends JpaRepository<ReservaEntity, Long> {

    long countByCanchaIdAndEstadoInAndFechaGreaterThanEqual(Long canchaId, Collection<EstadoReserva> estados,
                                                            LocalDate desde);

    List<ReservaEntity> findByEstado(EstadoReserva estado);

    long countByClienteIdAndMetodoPagoAndEstado(Long clienteId, MetodoPago metodoPago, EstadoReserva estado);

    long countByClienteIdAndMetodoPagoAndEstadoIn(Long clienteId, MetodoPago metodoPago, Collection<EstadoReserva> estados);

    List<ReservaEntity> findByClienteIdAndEstadoInOrderByFechaAscInicioMinutosAsc(Long clienteId,
                                                                                  Collection<EstadoReserva> estados);

    Slice<ReservaEntity> findByClienteIdAndEstadoIn(Long clienteId, Collection<EstadoReserva> estados, Pageable pagina);

    List<ReservaEntity> findByEstadoAndVenceComprobanteLessThanEqual(EstadoReserva estado, LocalDateTime limite);

    List<ReservaEntity> findByEstadoInAndFechaBetween(Collection<EstadoReserva> estados, LocalDate desde, LocalDate hasta);

    List<ReservaEntity> findByEstadoAndFechaLessThanEqual(EstadoReserva estado, LocalDate hasta);

    List<ReservaEntity> findByClienteIdAndEstadoOrderByVenceComprobanteAsc(Long clienteId, EstadoReserva estado);
}
