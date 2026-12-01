package com.canchapp.notificaciones.domain;

import com.canchapp.shared.domain.ExcepcionNegocio;

/** Un dato de avisos o de dispositivos que no sirve (página, tamaño, token FCM). */
public class NotificacionInvalidaException extends ExcepcionNegocio {

    public NotificacionInvalidaException(String mensaje) {
        super("DATOS_INVALIDOS", mensaje, Tipo.DATOS_INVALIDOS);
    }
}
