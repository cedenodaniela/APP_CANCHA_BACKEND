package com.canchapp.usuarios.domain;

import com.canchapp.shared.domain.ExcepcionNegocio;

/**
 * RF-22: una acción sobre una cuenta de administrador que no se permite en su estado actual.
 * Cada caso tiene su propio código para que el panel pueda reaccionar sin leer el mensaje.
 */
public class OperacionAdministradorInvalidaException extends ExcepcionNegocio {

    private OperacionAdministradorInvalidaException(String codigo, String mensaje) {
        super(codigo, mensaje, Tipo.CONFLICTO);
    }

    /** RF-22: «no se puede desactivar el último administrador activo». */
    public static OperacionAdministradorInvalidaException ultimoAdministrador() {
        return new OperacionAdministradorInvalidaException("ULTIMO_ADMINISTRADOR",
                "No se puede desactivar el último administrador activo.");
    }

    /** RF-22: un administrador desactiva y reactiva <b>otras</b> cuentas, no la suya. */
    public static OperacionAdministradorInvalidaException cuentaPropia() {
        return new OperacionAdministradorInvalidaException("CUENTA_PROPIA",
                "No puedes desactivar tu propia cuenta. Pídeselo a otro administrador.");
    }

    /** Solo se reenvía la invitación a una cuenta activa que todavía no creó su contraseña. */
    public static OperacionAdministradorInvalidaException invitacionNoAplica(EstadoCuenta estado) {
        String mensaje = estado == EstadoCuenta.INACTIVA
                ? "La cuenta está desactivada. Reactívala antes de reenviar la invitación."
                : "Esta cuenta ya creó su contraseña. Si la olvidó, puede recuperarla desde la app.";
        return new OperacionAdministradorInvalidaException("INVITACION_NO_APLICA", mensaje);
    }
}
