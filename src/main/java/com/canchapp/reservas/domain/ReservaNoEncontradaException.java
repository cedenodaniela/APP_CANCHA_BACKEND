package com.canchapp.reservas.domain;

import com.canchapp.shared.domain.ExcepcionNegocio;

/**
 * La reserva no existe o no es del cliente que la pide. Para un cliente las dos cosas se ven igual,
 * así nadie puede averiguar qué reservas tienen otros (RNF-03).
 */
public class ReservaNoEncontradaException extends ExcepcionNegocio {

    public ReservaNoEncontradaException() {
        super("RESERVA_NO_ENCONTRADA", "No encontramos esa reserva.", Tipo.NO_ENCONTRADO);
    }
}
