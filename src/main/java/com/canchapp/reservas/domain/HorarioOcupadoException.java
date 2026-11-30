package com.canchapp.reservas.domain;

import com.canchapp.shared.domain.ExcepcionNegocio;

/**
 * Alguno de los bloques pedidos ya tiene otra reserva activa o está bloqueado (RN-04). Si dos
 * clientes piden el mismo bloque a la vez, el segundo recibe esta excepción.
 *
 * @see "RN-04 · nunca doble reserva"
 */
public class HorarioOcupadoException extends ExcepcionNegocio {

    public HorarioOcupadoException() {
        super("HORARIO_OCUPADO", "Este horario ya fue reservado. Elige otro.", Tipo.CONFLICTO);
    }
}
