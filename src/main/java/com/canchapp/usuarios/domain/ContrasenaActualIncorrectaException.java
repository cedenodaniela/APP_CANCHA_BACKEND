package com.canchapp.usuarios.domain;

import com.canchapp.shared.domain.ExcepcionNegocio;

/**
 * Al cambiar la contraseña desde «Mi perfil», la contraseña actual no coincide (RF-24).
 * <p>
 * Es un 400 y no un 401: la sesión sigue siendo válida, solo falló un dato del formulario. Si fuera
 * 401, la app cerraría la sesión.
 */
public class ContrasenaActualIncorrectaException extends ExcepcionNegocio {

    public static final String CODIGO = "CONTRASENA_ACTUAL_INCORRECTA";

    public ContrasenaActualIncorrectaException() {
        super(CODIGO, "La contraseña actual no es correcta.", Tipo.DATOS_INVALIDOS);
    }
}
