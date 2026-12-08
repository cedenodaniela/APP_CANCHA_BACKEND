package com.canchapp.usuarios.infrastructure.entity;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio Spring Data de {@link UserEntity}. Las consultas se derivan del nombre del método.
 */
public interface UserEntityRepository extends JpaRepository<UserEntity, Long> {

    Optional<UserEntity> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByRol(String rol);

    List<UserEntity> findByRolAndActivoTrue(String rol);

    List<UserEntity> findByRolOrderByNombreAscApellidoAsc(String rol);

    /** {@code SELECT ... FOR UPDATE}: bloquea las filas hasta que termine la transacción (RF-22). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserEntity u where u.rol = :rol and u.activo = true order by u.id")
    List<UserEntity> bloquearActivosPorRol(@Param("rol") String rol);
}
