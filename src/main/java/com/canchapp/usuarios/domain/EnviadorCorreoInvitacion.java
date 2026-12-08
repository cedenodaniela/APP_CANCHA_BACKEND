package com.canchapp.usuarios.domain;

/**
 * Puerto que envía el correo de invitación a un administrador nuevo (RF-22). SMTP en infraestructura.
 * <p>
 * A diferencia de la recuperación (RF-02), aquí no hay nada que ocultar: quien invita ya sabe que la
 * cuenta existe. Por eso informa si el envío falló, para que el panel ofrezca reenviarla.
 */
public interface EnviadorCorreoInvitacion {

    /**
     * @param enlace dirección para crear la contraseña, con el token en claro
     * @return {@code false} si el servidor de correo no aceptó el mensaje
     */
    boolean enviar(String email, String nombre, String enlace);
}
