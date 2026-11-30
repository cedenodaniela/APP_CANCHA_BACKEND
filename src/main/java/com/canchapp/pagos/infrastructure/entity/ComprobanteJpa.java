package com.canchapp.pagos.infrastructure.entity;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/** Repositorio Spring Data de {@link ComprobanteEntity}. */
public interface ComprobanteJpa extends JpaRepository<ComprobanteEntity, Long> {

    Optional<ComprobanteEntity> findByReservaId(Long reservaId);
}
