package com.canchapp.usuarios.application;

import com.canchapp.usuarios.domain.CorreoYaRegistradoException;
import com.canchapp.usuarios.domain.EnviadorCorreoInvitacion;
import com.canchapp.usuarios.domain.GeneradorToken;
import com.canchapp.usuarios.domain.TokenRecuperacionRepository;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;

import java.time.Clock;
import java.time.Instant;

/**
 * Un administrador crea la cuenta de otro con nombre y correo, y le envía la invitación (RF-22).
 * <p>
 * La cuenta nace sin contraseña y no puede iniciar sesión hasta que el invitado la crea con el
 * enlace. Si el correo no sale, la cuenta queda creada igual y se reenvía desde el panel.
 * La capa web lo ejecuta en una transacción.
 *
 * @see "RF-22 · Configuración del complejo y usuarios administradores"
 */
public class InvitarAdministradorUseCase {

    private final UsuarioRepository usuarios;
    private final TokenRecuperacionRepository tokens;
    private final EnvioInvitacion envio;
    private final Clock reloj;

    /**
     * @param urlEnlace dirección de la página del panel donde se crea la contraseña; el token se
     *                  agrega como parámetro {@code token}
     */
    public InvitarAdministradorUseCase(UsuarioRepository usuarios, TokenRecuperacionRepository tokens,
                                       GeneradorToken generador, EnviadorCorreoInvitacion correo,
                                       Clock reloj, String urlEnlace) {
        this.usuarios = usuarios;
        this.tokens = tokens;
        this.envio = new EnvioInvitacion(tokens, generador, correo, urlEnlace);
        this.reloj = reloj;
    }

    /**
     * @throws com.canchapp.usuarios.domain.DatosInvalidosException si falta el nombre o el apellido,
     *         o el correo no tiene formato válido
     * @throws CorreoYaRegistradoException si ya existe una cuenta, de cliente o de administrador,
     *         con ese correo
     */
    public ResultadoInvitacion ejecutar(String nombre, String apellido, String email) {
        Instant ahora = reloj.instant();
        Usuario invitado = Usuario.invitarAdministrador(nombre, apellido, email, ahora);
        if (usuarios.existsByEmail(invitado.getEmail())) {
            throw new CorreoYaRegistradoException();
        }
        Usuario guardado = usuarios.save(invitado);
        boolean enviado = envio.enviar(guardado, ahora);
        return ResultadoInvitacion.de(AdministradorResumen.de(guardado, tokens, ahora), enviado);
    }
}
