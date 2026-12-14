package com.canchapp.reservas.application;

import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.configuracion.domain.PoliticaReserva;
import com.canchapp.reservas.domain.ReglaEfectivo;
import com.canchapp.reservas.domain.ReservaRepository;

import java.util.Optional;

/**
 * Si un cliente puede reservar pagando en efectivo y, si no, por qué (RF-10).
 * <p>
 * Es el único lugar que junta los conteos del cliente con la política vigente. Lo usan la cotización
 * de la reserva (pantalla 3) y «Mi perfil» (RF-24), para que los dos muestren siempre lo mismo.
 *
 * @see ReglaEfectivo
 * @see "RN-07 · máximo de reservas en efectivo activas"
 * @see "RN-08 · restricción tras una inasistencia"
 */
public class ConsultarPagoEfectivoUseCase {

    /**
     * @param permitido     si puede elegir efectivo ahora
     * @param motivo        por qué no puede, para mostrarlo tal cual; {@code null} si puede
     * @param inasistencias reservas en efectivo del cliente que terminaron en {@code NO_ASISTIO}
     */
    public record PagoEfectivo(boolean permitido, String motivo, int inasistencias) {
    }

    private final ReservaRepository reservas;
    private final ConfiguracionRepository configuracion;

    public ConsultarPagoEfectivoUseCase(ReservaRepository reservas, ConfiguracionRepository configuracion) {
        this.reservas = reservas;
        this.configuracion = configuracion;
    }

    public PagoEfectivo ejecutar(Long clienteId) {
        PoliticaReserva politica = configuracion.obtener().politica();
        int inasistencias = reservas.contarInasistencias(clienteId);
        Optional<String> motivo = ReglaEfectivo.motivoParaNoPermitir(
                reservas.contarEfectivoPorPagar(clienteId), politica.maxReservasEfectivo(),
                inasistencias, politica.limitarTrasInasistencia());
        return new PagoEfectivo(motivo.isEmpty(), motivo.orElse(null), inasistencias);
    }
}
