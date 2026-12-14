package com.canchapp.usuarios.application;

import com.canchapp.usuarios.domain.CuentaNoDisponibleException;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;

import java.time.Clock;

/**
 * «Mi perfil»: el usuario cambia su nombre, apellido y teléfono (RF-24).
 * <p>
 * El usuario sale siempre del token: no hay forma de editar otra cuenta. El correo y el rol no se
 * reciben, así que no pueden cambiar.
 *
 * @see "RF-24 · Mi perfil"
 */
public class ActualizarPerfilUseCase {

    /** Lo que el usuario puede cambiar de su cuenta. */
    public record DatosPerfil(String nombre, String apellido, String telefono) {
    }

    private final UsuarioRepository usuarios;
    private final Clock reloj;

    public ActualizarPerfilUseCase(UsuarioRepository usuarios, Clock reloj) {
        this.usuarios = usuarios;
        this.reloj = reloj;
    }

    /**
     * @param usuarioId el del token
     * @return la cuenta ya guardada
     * @throws com.canchapp.usuarios.domain.DatosInvalidosException si falta el nombre o el apellido
     * @throws CuentaNoDisponibleException si la cuenta ya no existe o está desactivada
     */
    public Usuario ejecutar(Long usuarioId, DatosPerfil datos) {
        Usuario actual = usuarios.findById(usuarioId).filter(Usuario::isActivo)
                .orElseThrow(CuentaNoDisponibleException::new);
        return usuarios.save(actual.actualizarDatos(datos.nombre(), datos.apellido(), datos.telefono(),
                reloj.instant()));
    }
}
