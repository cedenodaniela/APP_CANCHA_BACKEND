package com.canchapp.usuarios.application;

import com.canchapp.usuarios.domain.CodificadorContrasena;
import com.canchapp.usuarios.domain.ContrasenaActualIncorrectaException;
import com.canchapp.usuarios.domain.CuentaNoDisponibleException;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;

import java.time.Clock;

/**
 * «Mi perfil»: el usuario cambia su contraseña dando la actual (RF-24).
 * <p>
 * Pedir la actual evita que alguien con el celular desbloqueado y la sesión abierta se quede con la
 * cuenta. La confirmación de la nueva la compara la app: es un control del formulario, no una regla.
 * El cambio no cierra las sesiones de otros dispositivos (pendiente del DERCAS §8.3).
 *
 * @see "RF-24 · Mi perfil"
 */
public class CambiarContrasenaUseCase {

    private final UsuarioRepository usuarios;
    private final CodificadorContrasena codificador;
    private final Clock reloj;

    public CambiarContrasenaUseCase(UsuarioRepository usuarios, CodificadorContrasena codificador, Clock reloj) {
        this.usuarios = usuarios;
        this.codificador = codificador;
        this.reloj = reloj;
    }

    /**
     * @param usuarioId el del token
     * @throws ContrasenaActualIncorrectaException si la actual no coincide; no se cambia nada
     * @throws com.canchapp.usuarios.domain.DatosInvalidosException si la nueva no cumple las reglas
     *         del registro
     * @throws CuentaNoDisponibleException si la cuenta ya no existe o está desactivada
     */
    public void ejecutar(Long usuarioId, String actual, String nueva) {
        Usuario usuario = usuarios.findById(usuarioId).filter(Usuario::isActivo)
                .orElseThrow(CuentaNoDisponibleException::new);
        if (actual == null || !usuario.tieneContrasena() || !codificador.coincide(actual, usuario.getHashContrasena())) {
            throw new ContrasenaActualIncorrectaException();
        }
        Usuario.validarContrasena(nueva);
        usuarios.save(usuario.cambiarContrasena(codificador.codificar(nueva), reloj.instant()));
    }
}
