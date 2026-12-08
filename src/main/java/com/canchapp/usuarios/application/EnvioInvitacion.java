package com.canchapp.usuarios.application;

import com.canchapp.usuarios.domain.EnviadorCorreoInvitacion;
import com.canchapp.usuarios.domain.GeneradorToken;
import com.canchapp.usuarios.domain.TokenRecuperacion;
import com.canchapp.usuarios.domain.TokenRecuperacionRepository;
import com.canchapp.usuarios.domain.Usuario;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * Emite el enlace de invitación y lo envía por correo (RF-22). Lo comparten invitar y reenviar.
 * <p>
 * Usa el mismo mecanismo de RF-02: se anulan los enlaces anteriores, se guarda solo el hash y el
 * enlace sirve una vez durante {@link TokenRecuperacion#VIGENCIA}.
 */
class EnvioInvitacion {

    private final TokenRecuperacionRepository tokens;
    private final GeneradorToken generador;
    private final EnviadorCorreoInvitacion correo;
    private final String urlEnlace;

    EnvioInvitacion(TokenRecuperacionRepository tokens, GeneradorToken generador,
                    EnviadorCorreoInvitacion correo, String urlEnlace) {
        this.tokens = tokens;
        this.generador = generador;
        this.correo = correo;
        this.urlEnlace = urlEnlace;
    }

    /** @return {@code true} si el correo salió */
    boolean enviar(Usuario administrador, Instant ahora) {
        tokens.anularPendientes(administrador.getId(), ahora);
        String token = generador.generar();
        tokens.save(TokenRecuperacion.emitir(administrador.getId(), token, ahora));
        String separador = urlEnlace.contains("?") ? "&" : "?";
        String enlace = urlEnlace + separador + "token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        return correo.enviar(administrador.getEmail(), administrador.getNombre(), enlace);
    }
}
