package com.canchapp.reservas.domain;

import com.canchapp.shared.domain.ExcepcionNegocio;

/**
 * Otra persona cambió la reserva entre que se leyó y se guardó: por ejemplo, dos administradores
 * revisando el mismo comprobante (RF-09). El segundo cambio no se aplica; hay que volver a cargarla.
 */
public class ReservaModificadaException extends ExcepcionNegocio {

    public ReservaModificadaException() {
        super("RESERVA_MODIFICADA", "Otra persona acaba de cambiar esta reserva. Vuelve a cargarla para ver su estado.",
                Tipo.CONFLICTO);
    }
}
