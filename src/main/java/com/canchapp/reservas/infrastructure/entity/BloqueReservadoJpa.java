package com.canchapp.reservas.infrastructure.entity;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

/** Repositorio Spring Data de {@link BloqueReservadoEntity}. */
public interface BloqueReservadoJpa extends JpaRepository<BloqueReservadoEntity, Long> {

    @Query("select b.minuto from BloqueReservadoEntity b"
            + " where b.activo = true and b.canchaId = :canchaId and b.fecha = :fecha")
    List<Integer> minutosActivos(@Param("canchaId") Long canchaId, @Param("fecha") LocalDate fecha);

    @Query("select count(distinct b.reservaId) from BloqueReservadoEntity b where b.activo = true"
            + " and b.canchaId = :canchaId and b.fecha = :fecha and b.minuto >= :inicio and b.minuto < :fin")
    long contarReservasEnRango(@Param("canchaId") Long canchaId, @Param("fecha") LocalDate fecha,
                               @Param("inicio") int inicio, @Param("fin") int fin);

    @Query("select count(distinct b.reservaId) from BloqueReservadoEntity b where b.activo = true"
            + " and b.fecha = :fecha and b.minuto >= :inicio and b.minuto < :fin")
    long contarReservasEnRangoDelComplejo(@Param("fecha") LocalDate fecha, @Param("inicio") int inicio,
                                          @Param("fin") int fin);

    @Modifying
    @Query("update BloqueReservadoEntity b set b.activo = :activo where b.reservaId = :reservaId")
    int actualizarActivo(@Param("reservaId") Long reservaId, @Param("activo") boolean activo);
}
