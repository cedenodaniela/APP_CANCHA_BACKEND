package com.canchapp.usuarios.application;

import com.canchapp.usuarios.domain.AdministradorNoEncontradoException;
import com.canchapp.usuarios.domain.EnviadorCorreoInvitacion;
import com.canchapp.usuarios.domain.EstadoCuenta;
import com.canchapp.usuarios.domain.GeneradorToken;
import com.canchapp.usuarios.domain.OperacionAdministradorInvalidaException;
import com.canchapp.usuarios.domain.Rol;
import com.canchapp.usuarios.domain.TokenRecuperacionRepository;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;

import java.time.Clock;
import java.time.Instant;

/**
 * Reenvía la invitación a un administrador que todavía no crea su contraseña (RF-22). El enlace
 * anterior deja de servir: solo vale el último.
 *
 * @see "RF-22: si el enlace vence, se puede reenviar desde el panel"
 */
public class ReenviarInvitacionUseCase {

    private final UsuarioRepository usuarios;
    private final TokenRecuperacionRepository tokens;
    private final EnvioInvitacion envio;
    private final Clock reloj;

    public ReenviarInvitacionUseCase(UsuarioRepository usuarios, TokenRecuperacionRepository tokens,
                                     GeneradorToken generador, EnviadorCorreoInvitacion correo,
                                     Clock reloj, String urlEnlace) {
        this.usuarios = usuarios;
        this.tokens = tokens;
        this.envio = new EnvioInvitacion(tokens, generador, correo, urlEnlace);
        this.reloj = reloj;
    }

    /**
     * @throws AdministradorNoEncontradoException si el id no es de un administrador
     * @throws OperacionAdministradorInvalidaException {@code INVITACION_NO_APLICA} si la cuenta ya
     *         tiene contraseña o está desactivada
     */
    public ResultadoInvitacion ejecutar(Long administradorId) {
        Usuario administrador = usuarios.findById(administradorId)
                .filter(u -> u.getRol() == Rol.ADMINISTRADOR)
                .orElseThrow(AdministradorNoEncontradoException::new);
        if (administrador.estadoCuenta() != EstadoCuenta.INVITADA) {
            throw OperacionAdministradorInvalidaException.invitacionNoAplica(administrador.estadoCuenta());
        }
        Instant ahora = reloj.instant();
        boolean enviado = envio.enviar(administrador, ahora);
        return ResultadoInvitacion.de(AdministradorResumen.de(administrador, tokens, ahora), enviado);
    }
}
