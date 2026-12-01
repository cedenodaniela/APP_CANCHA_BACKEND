package com.canchapp.notificaciones.domain;

import com.canchapp.shared.domain.ExcepcionNegocio;

/** El aviso no existe o es de otro usuario: para quien lo pide, las dos cosas se ven igual (RNF-03). */
public class AvisoNoEncontradoException extends ExcepcionNegocio {

    public AvisoNoEncontradoException() {
        super("AVISO_NO_ENCONTRADO", "No encontramos ese aviso.", Tipo.NO_ENCONTRADO);
    }
}
