package com.canchapp.usuarios.domain;

import com.canchapp.shared.domain.ExcepcionNegocio;

/**
 * La cuenta del token ya no existe o fue desactivada (RF-22, RF-24).
 * <p>
 * Normalmente {@code ValidadorUsuarioActivo} rechaza ese token antes de llegar al caso de uso; esto
 * cubre el caso en que la cuenta cambia durante la misma solicitud.
 */
public class CuentaNoDisponibleException extends ExcepcionNegocio {

    public CuentaNoDisponibleException() {
        super("NO_AUTENTICADO", "Tu sesión ya no es válida. Inicia sesión otra vez.", Tipo.NO_AUTENTICADO);
    }
}
