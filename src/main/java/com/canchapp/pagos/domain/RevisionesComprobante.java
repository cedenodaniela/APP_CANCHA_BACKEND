package com.canchapp.pagos.domain;

import com.canchapp.reservas.domain.EstadoReserva;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Revisión de los comprobantes por el administrador e historial (RF-09).
 * <p>
 * Cada comprobante guarda su resultado, cuándo se revisó y quién lo hizo. El historial no depende del
 * estado actual de la reserva, que después puede pasar a completada o cancelada.
 */
public interface RevisionesComprobante {

    /** Cómo terminó la revisión de un comprobante. */
    enum Resultado { APROBADO, RECHAZADO }

    /** Qué comprobantes listar. */
    enum Filtro { POR_REVISAR, APROBADOS, RECHAZADOS, TODOS }

    /**
     * Un comprobante del historial.
     *
     * @param resultado {@code null} si está por revisar
     * @param revisadoEn {@code null} si está por revisar o se revisó antes de que se guardara (V14)
     * @param revisadoPor nombre del administrador; {@code null} en los mismos casos
     * @param montoEsperado lo que debía transferir: el total menos el saldo a favor aplicado (RF-11)
     */
    record ComprobanteRevisado(Long reservaId, String cliente, String telefono, String cancha, LocalDate fecha,
                               int minutoInicio, int minutoFin, BigDecimal total, BigDecimal montoEsperado,
                               EstadoReserva estadoReserva, Instant subidoEn, Resultado resultado, Instant revisadoEn,
                               String revisadoPor, String motivoRechazo) {
    }

    record Pagina(List<ComprobanteRevisado> comprobantes, int pagina, int tamano, long total) {
    }

    /**
     * Guarda el resultado de la revisión del comprobante de esa reserva.
     *
     * @param administradorId {@code null} si no se sabe quién revisó
     */
    void registrar(Long reservaId, Resultado resultado, Long administradorId, Instant cuando);

    /** Del comprobante más reciente al más antiguo. */
    Pagina historial(Filtro filtro, int pagina, int tamano);
}
