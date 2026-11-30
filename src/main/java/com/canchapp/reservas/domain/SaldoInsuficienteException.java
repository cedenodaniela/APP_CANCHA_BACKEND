package com.canchapp.reservas.domain;

import com.canchapp.shared.domain.ExcepcionNegocio;

/** El saldo a favor ya no alcanza para lo que se quiso usar (RN-10: nunca queda negativo). */
public class SaldoInsuficienteException extends ExcepcionNegocio {

    public SaldoInsuficienteException() {
        super("SALDO_INSUFICIENTE", "Tu saldo a favor cambió y ya no alcanza. Vuelve a revisar la reserva.", Tipo.CONFLICTO);
    }
}
