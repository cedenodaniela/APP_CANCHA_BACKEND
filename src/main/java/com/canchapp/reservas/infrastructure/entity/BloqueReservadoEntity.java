package com.canchapp.reservas.infrastructure.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;

/**
 * Entidad JPA de la tabla {@code bloque_reservado} (migración V6, RF-07): un bloque de 30 minutos
 * de una reserva. El índice único parcial {@code ux_bloque_reservado_activo} impide que dos
 * bloques activos compartan cancha, fecha y minuto (RN-04).
 */
@Entity
@Table(name = "bloque_reservado")
public class BloqueReservadoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "reserva_id", nullable = false)
    private Long reservaId;

    @Column(name = "cancha_id", nullable = false)
    private Long canchaId;

    @Column(name = "fecha", nullable = false)
    private LocalDate fecha;

    @Column(name = "minuto", nullable = false)
    private Integer minuto;

    @Column(name = "activo", nullable = false)
    private boolean activo;

    protected BloqueReservadoEntity() {
    }

    public BloqueReservadoEntity(Long reservaId, Long canchaId, LocalDate fecha, int minuto, boolean activo) {
        this.reservaId = reservaId;
        this.canchaId = canchaId;
        this.fecha = fecha;
        this.minuto = minuto;
        this.activo = activo;
    }

    public Long getId() { return id; }
    public Long getReservaId() { return reservaId; }
    public Long getCanchaId() { return canchaId; }
    public LocalDate getFecha() { return fecha; }
    public Integer getMinuto() { return minuto; }
    public boolean isActivo() { return activo; }
}
