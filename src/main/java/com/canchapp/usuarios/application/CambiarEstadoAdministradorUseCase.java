package com.canchapp.usuarios.application;

import com.canchapp.usuarios.domain.AdministradorNoEncontradoException;
import com.canchapp.usuarios.domain.OperacionAdministradorInvalidaException;
import com.canchapp.usuarios.domain.Rol;
import com.canchapp.usuarios.domain.TokenRecuperacionRepository;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Un administrador desactiva o reactiva la cuenta de <b>otro</b> administrador (RF-22).
 * <p>
 * Nunca deja el sistema sin un administrador que pueda entrar: antes de desactivar bloquea las
 * cuentas activas y comprueba que quede al menos otra con contraseña. Al desactivar se anulan los
 * enlaces pendientes de la cuenta, para que una invitación ya enviada no la vuelva a habilitar.
 * La capa web lo ejecuta en una transacción, que es la que mantiene el bloqueo.
 *
 * @see "RF-22: no se puede desactivar el último administrador activo"
 */
public class CambiarEstadoAdministradorUseCase {

    private final UsuarioRepository usuarios;
    private final TokenRecuperacionRepository tokens;
    private final Clock reloj;

    public CambiarEstadoAdministradorUseCase(UsuarioRepository usuarios, TokenRecuperacionRepository tokens,
                                             Clock reloj) {
        this.usuarios = usuarios;
        this.tokens = tokens;
        this.reloj = reloj;
    }

    /**
     * @param solicitanteId administrador que hace el cambio (el de la sesión)
     * @param activo        {@code true} para reactivar, {@code false} para desactivar
     * @throws AdministradorNoEncontradoException si el id no es de un administrador
     * @throws OperacionAdministradorInvalidaException {@code CUENTA_PROPIA} si intenta cambiar su
     *         propia cuenta, o {@code ULTIMO_ADMINISTRADOR} si dejaría el sistema sin administradores
     */
    public AdministradorResumen ejecutar(Long solicitanteId, Long administradorId, boolean activo) {
        if (Objects.equals(solicitanteId, administradorId)) {
            throw OperacionAdministradorInvalidaException.cuentaPropia();
        }
        Instant ahora = reloj.instant();
        List<Usuario> activos = activo ? List.of() : usuarios.bloquearAdministradoresActivos();
        Usuario administrador = usuarios.findById(administradorId)
                .filter(u -> u.getRol() == Rol.ADMINISTRADOR)
                .orElseThrow(AdministradorNoEncontradoException::new);

        if (administrador.isActivo() == activo) {
            return AdministradorResumen.de(administrador, tokens, ahora);
        }
        Usuario cambiado;
        if (activo) {
            cambiado = administrador.reactivar(ahora);
        } else {
            boolean quedaOtro = activos.stream()
                    .anyMatch(u -> !u.getId().equals(administradorId) && u.puedeIniciarSesion());
            if (!quedaOtro) {
                throw OperacionAdministradorInvalidaException.ultimoAdministrador();
            }
            tokens.anularPendientes(administradorId, ahora);
            cambiado = administrador.desactivar(ahora);
        }
        return AdministradorResumen.de(usuarios.save(cambiado), tokens, ahora);
    }
}
