package com.canchapp.notificaciones.infrastructure.entity;

import com.canchapp.notificaciones.domain.TipoAviso;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** Repositorio Spring Data de {@link AvisoEntity}. */
public interface AvisoJpa extends JpaRepository<AvisoEntity, Long> {

    List<AvisoEntity> findByUsuarioIdOrderByFechaCreacionDesc(Long usuarioId);

    boolean existsByReservaIdAndTipo(Long reservaId, TipoAviso tipo);
}
