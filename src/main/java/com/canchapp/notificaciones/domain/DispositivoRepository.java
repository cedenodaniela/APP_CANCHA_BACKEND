package com.canchapp.notificaciones.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/** Los tokens FCM de los celulares de cada usuario (RF-16). */
public interface DispositivoRepository {

    /**
     * Registra el token para el usuario. Si ya estaba registrado para otro usuario (otra persona inició
     * sesión en ese celular), pasa a este.
     */
    void registrar(Long usuarioId, String token, Instant ahora);

    /** Al cerrar sesión: ese celular deja de recibir los avisos del usuario. */
    void eliminar(Long usuarioId, String token);

    /** Los que FCM dio por inválidos. */
    void eliminarTokens(Collection<String> tokens);

    List<String> tokensDe(Long usuarioId);
}
