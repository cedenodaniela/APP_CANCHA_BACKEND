package com.canchapp.usuarios.domain;

import com.canchapp.shared.domain.ExcepcionNegocio;

/** RF-22: el id no corresponde a una cuenta de administrador. */
public class AdministradorNoEncontradoException extends ExcepcionNegocio {

    public AdministradorNoEncontradoException() {
        super("ADMINISTRADOR_NO_ENCONTRADO", "No encontramos esa cuenta de administrador.", Tipo.NO_ENCONTRADO);
    }
}
