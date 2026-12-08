package com.canchapp.usuarios.domain;

/**
 * Estado de una cuenta de administrador en el panel (RF-22).
 *
 * @see Usuario#estadoCuenta()
 */
public enum EstadoCuenta {
    /** Creó su contraseña y puede iniciar sesión. */
    ACTIVA,
    /** Fue invitada y todavía no crea su contraseña: no puede iniciar sesión. */
    INVITADA,
    /** Fue desactivada por otro administrador: no puede iniciar sesión. */
    INACTIVA
}
