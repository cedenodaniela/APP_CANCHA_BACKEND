package com.canchapp.usuarios.application;

import com.canchapp.usuarios.domain.TokenRecuperacion;

/**
 * Resultado de invitar o reenviar la invitación (RF-22), con el texto que muestra el panel.
 *
 * @param correoEnviado {@code false} si la cuenta quedó lista pero el correo no salió
 */
public record ResultadoInvitacion(AdministradorResumen administrador, boolean correoEnviado, String mensaje) {

    static ResultadoInvitacion de(AdministradorResumen administrador, boolean correoEnviado) {
        String email = administrador.usuario().getEmail();
        String mensaje = correoEnviado
                ? "Enviamos la invitación a " + email + ". El enlace vence en "
                  + TokenRecuperacion.VIGENCIA.toMinutes() + " minutos."
                : "No pudimos enviar el correo a " + email + ". Revisa el correo del servidor y usa «Reenviar invitación».";
        return new ResultadoInvitacion(administrador, correoEnviado, mensaje);
    }
}
