package com.canchapp.reservas.domain;

import java.util.Optional;

/**
 * Cuándo un cliente puede reservar pagando en efectivo (RF-10).
 * <p>
 * Java puro: recibe los conteos y los parámetros de {@code PoliticaReserva}, nunca valores fijos.
 *
 * @see "RN-07 · máximo maxReservasEfectivo reservas en efectivo activas por cliente"
 * @see "RN-08 · tras una inasistencia en efectivo, si la política está activa, solo transferencia"
 */
public final class ReglaEfectivo {

    private ReglaEfectivo() {
    }

    /**
     * @param activasEnEfectivo     reservas del cliente en efectivo que siguen {@code CONFIRMADA}
     * @param maxReservasEfectivo   de {@code PoliticaReserva}; 0 significa que el complejo no acepta efectivo
     * @param inasistencias         reservas del cliente en efectivo que terminaron en {@code NO_ASISTIO}
     * @param limitarTrasInasistencia de {@code PoliticaReserva}
     * @return vacío si puede pagar en efectivo; si no, el motivo para mostrarle
     */
    public static Optional<String> motivoParaNoPermitir(int activasEnEfectivo, int maxReservasEfectivo,
                                                        int inasistencias, boolean limitarTrasInasistencia) {
        if (maxReservasEfectivo <= 0) {
            return Optional.of("El complejo no recibe reservas en efectivo por ahora. Puedes pagar por transferencia.");
        }
        if (limitarTrasInasistencia && inasistencias > 0) {
            return Optional.of("Por una inasistencia anterior, solo puedes reservar pagando por transferencia.");
        }
        if (activasEnEfectivo >= maxReservasEfectivo) {
            String cuantas = maxReservasEfectivo == 1 ? "una reserva" : maxReservasEfectivo + " reservas";
            return Optional.of("Ya tienes " + cuantas + " en efectivo por pagar. Para reservar otra, paga por transferencia.");
        }
        return Optional.empty();
    }
}
