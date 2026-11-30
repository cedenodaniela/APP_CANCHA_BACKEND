package com.canchapp.reservas.infrastructure.entity;

import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Entidad JPA de la tabla {@code reserva} (migración V6, RF-07). */
@Entity
@Table(name = "reserva")
public class ReservaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "cliente_id", nullable = false)
    private Long clienteId;

    @Column(name = "cancha_id", nullable = false)
    private Long canchaId;

    @Column(name = "fecha", nullable = false)
    private LocalDate fecha;

    @Column(name = "inicio_minutos", nullable = false)
    private Integer inicioMinutos;

    @Column(name = "fin_minutos", nullable = false)
    private Integer finMinutos;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_pago", nullable = false, length = 20)
    private MetodoPago metodoPago;

    @Column(name = "total", nullable = false, precision = 8, scale = 2)
    private BigDecimal total;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 30)
    private EstadoReserva estado;

    @Column(name = "fecha_creacion", nullable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    @Column(name = "vence_comprobante")
    private LocalDateTime venceComprobante;

    @Column(name = "motivo_rechazo", length = 300)
    private String motivoRechazo;

    /** Bloqueo optimista (V8): un cambio sobre una versión vieja de la reserva se rechaza. */
    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    /** El cliente intentó cancelar mientras estaba en verificación (V10, RN-11). */
    @Column(name = "cancelacion_solicitada", nullable = false)
    private boolean cancelacionSolicitada;

    /** Parte del total pagada con saldo a favor (V11, RF-11). */
    @Column(name = "saldo_aplicado", nullable = false, precision = 8, scale = 2)
    private BigDecimal saldoAplicado;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getClienteId() { return clienteId; }
    public void setClienteId(Long clienteId) { this.clienteId = clienteId; }
    public Long getCanchaId() { return canchaId; }
    public void setCanchaId(Long canchaId) { this.canchaId = canchaId; }
    public LocalDate getFecha() { return fecha; }
    public void setFecha(LocalDate fecha) { this.fecha = fecha; }
    public Integer getInicioMinutos() { return inicioMinutos; }
    public void setInicioMinutos(Integer inicioMinutos) { this.inicioMinutos = inicioMinutos; }
    public Integer getFinMinutos() { return finMinutos; }
    public void setFinMinutos(Integer finMinutos) { this.finMinutos = finMinutos; }
    public MetodoPago getMetodoPago() { return metodoPago; }
    public void setMetodoPago(MetodoPago metodoPago) { this.metodoPago = metodoPago; }
    public BigDecimal getTotal() { return total; }
    public void setTotal(BigDecimal total) { this.total = total; }
    public EstadoReserva getEstado() { return estado; }
    public void setEstado(EstadoReserva estado) { this.estado = estado; }
    public LocalDateTime getFechaCreacion() { return fechaCreacion; }
    public void setFechaCreacion(LocalDateTime fechaCreacion) { this.fechaCreacion = fechaCreacion; }
    public LocalDateTime getVenceComprobante() { return venceComprobante; }
    public void setVenceComprobante(LocalDateTime venceComprobante) { this.venceComprobante = venceComprobante; }
    public String getMotivoRechazo() { return motivoRechazo; }
    public void setMotivoRechazo(String motivoRechazo) { this.motivoRechazo = motivoRechazo; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
    public boolean isCancelacionSolicitada() { return cancelacionSolicitada; }
    public void setCancelacionSolicitada(boolean cancelacionSolicitada) { this.cancelacionSolicitada = cancelacionSolicitada; }
    public BigDecimal getSaldoAplicado() { return saldoAplicado; }
    public void setSaldoAplicado(BigDecimal saldoAplicado) { this.saldoAplicado = saldoAplicado; }
}
