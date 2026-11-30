package com.canchapp.pagos.domain;

import com.canchapp.shared.domain.ExcepcionNegocio;

/** La reserva todavía no tiene comprobante (RF-08). */
public class ComprobanteNoEncontradoException extends ExcepcionNegocio {

    public ComprobanteNoEncontradoException() {
        super("COMPROBANTE_NO_ENCONTRADO", "Esta reserva todavía no tiene comprobante.", Tipo.NO_ENCONTRADO);
    }
}
