package com.canchapp.notificaciones.domain;

import java.util.List;
import java.util.Set;

/**
 * Puerto para enviar un aviso por notificación push a los celulares de un usuario (RF-16).
 * <p>
 * El adaptador real es Firebase Cloud Messaging. Si el servidor no tiene credenciales de Firebase, se usa
 * uno que no envía nada: el aviso igual queda guardado y el usuario lo ve en la pantalla «Avisos».
 */
public interface EnviadorPush {

    /**
     * @param tokens los tokens FCM de los celulares del usuario
     * @return los tokens que FCM dio por inválidos (app desinstalada, token vencido), para borrarlos
     */
    Set<String> enviar(List<String> tokens, Aviso aviso);

    /** {@code false} si el servidor no tiene Firebase configurado: no hace falta ni buscar los tokens. */
    default boolean activo() {
        return true;
    }
}
