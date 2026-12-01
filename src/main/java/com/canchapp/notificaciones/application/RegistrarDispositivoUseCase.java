package com.canchapp.notificaciones.application;

import com.canchapp.notificaciones.domain.DispositivoRepository;
import com.canchapp.notificaciones.domain.NotificacionInvalidaException;

import java.time.Clock;

/**
 * Registra o quita el celular de un usuario para las notificaciones push (RF-16).
 * <p>
 * La app lo registra al iniciar sesión y cuando FCM le da un token nuevo; lo quita al cerrar sesión, para
 * que otra persona que use ese celular no reciba los avisos del usuario anterior.
 */
public class RegistrarDispositivoUseCase {

    /** Los tokens de FCM rondan los 160 caracteres; la columna admite 512. */
    public static final int LONGITUD_MAXIMA_TOKEN = 512;

    private final DispositivoRepository dispositivos;
    private final Clock reloj;

    public RegistrarDispositivoUseCase(DispositivoRepository dispositivos, Clock reloj) {
        this.dispositivos = dispositivos;
        this.reloj = reloj;
    }

    /** @throws NotificacionInvalidaException si el token está vacío o es demasiado largo */
    public void registrar(Long usuarioId, String token) {
        dispositivos.registrar(usuarioId, validar(token), reloj.instant());
    }

    /** @throws NotificacionInvalidaException si el token está vacío o es demasiado largo */
    public void eliminar(Long usuarioId, String token) {
        dispositivos.eliminar(usuarioId, validar(token));
    }

    private static String validar(String token) {
        if (token == null || token.isBlank()) {
            throw new NotificacionInvalidaException("Falta el token del dispositivo.");
        }
        String limpio = token.trim();
        if (limpio.length() > LONGITUD_MAXIMA_TOKEN) {
            throw new NotificacionInvalidaException("El token del dispositivo es demasiado largo.");
        }
        return limpio;
    }
}
