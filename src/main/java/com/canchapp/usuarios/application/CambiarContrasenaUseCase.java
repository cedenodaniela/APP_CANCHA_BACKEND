package com.canchapp.usuarios.application;

import com.canchapp.usuarios.domain.CodificadorContrasena;
import com.canchapp.usuarios.domain.ContrasenaActualIncorrectaException;
import com.canchapp.usuarios.application.IniciarSesionUseCase.Sesion;
import com.canchapp.usuarios.domain.CuentaNoDisponibleException;
import com.canchapp.usuarios.domain.EmisorToken;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;

import java.time.Clock;

/**
 * «Mi perfil»: el usuario cambia su contraseña dando la actual (RF-24).
 * <p>
 * Pedir la actual evita que alguien con el celular desbloqueado y la sesión abierta se quede con la
 * cuenta. La confirmación de la nueva la compara la app: es un control del formulario, no una regla.
 * El cambio cierra las sesiones de los otros dispositivos (DERCAS 0.8): devuelve un token nuevo para
 * que el que la cambió siga con la sesión abierta.
 *
 * @see "RF-24 · Mi perfil"
 */
public class CambiarContrasenaUseCase {

    private final UsuarioRepository usuarios;
    private final CodificadorContrasena codificador;
    private final EmisorToken emisor;
    private final Clock reloj;

    public CambiarContrasenaUseCase(UsuarioRepository usuarios, CodificadorContrasena codificador, EmisorToken emisor,
                                    Clock reloj) {
        this.usuarios = usuarios;
        this.codificador = codificador;
        this.emisor = emisor;
        this.reloj = reloj;
    }

    /**
     * @param usuarioId el del token
     * @throws ContrasenaActualIncorrectaException si la actual no coincide; no se cambia nada
     * @throws com.canchapp.usuarios.domain.DatosInvalidosException si la nueva no cumple las reglas
     *         del registro
     * @throws CuentaNoDisponibleException si la cuenta ya no existe o está desactivada
     * @return la sesión nueva: un token emitido después del cambio, que reemplaza al anterior
     */
    public Sesion ejecutar(Long usuarioId, String actual, String nueva) {
        Usuario usuario = usuarios.findById(usuarioId).filter(Usuario::isActivo)
                .orElseThrow(CuentaNoDisponibleException::new);
        if (actual == null || !usuario.tieneContrasena() || !codificador.coincide(actual, usuario.getHashContrasena())) {
            throw new ContrasenaActualIncorrectaException();
        }
        Usuario.validarContrasena(nueva);
        Usuario guardado = usuarios.save(usuario.cambiarContrasena(codificador.codificar(nueva), reloj.instant()));
        // El token se emite después de guardar: su emisión no es anterior al cambio.
        return new Sesion(emisor.emitir(guardado), guardado);
    }
}
