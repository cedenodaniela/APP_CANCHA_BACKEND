package com.canchapp.notificaciones.application;

/**
 * Configuración web pública de Firebase que el panel necesita para recibir notificaciones del navegador
 * (FCM web push, RF-16, DERCAS 0.9).
 * <p>
 * No son secretos: Firebase los publica en cada página que usa su SDK web. Se entregan desde el backend
 * para no escribirlos en el código del panel, y así cada ambiente usa su propio proyecto.
 *
 * @param activa {@code false} si falta algún dato o el backend no tiene push: el panel no ofrece activarlas
 */
public record ConfiguracionPushWeb(boolean activa, String apiKey, String projectId, String messagingSenderId,
                                   String appId, String vapidKey) {

    public static ConfiguracionPushWeb de(boolean pushActivo, String apiKey, String projectId,
                                          String messagingSenderId, String appId, String vapidKey) {
        boolean completa = pushActivo && lleno(apiKey) && lleno(projectId) && lleno(messagingSenderId)
                && lleno(appId) && lleno(vapidKey);
        return completa
                ? new ConfiguracionPushWeb(true, apiKey.trim(), projectId.trim(), messagingSenderId.trim(),
                        appId.trim(), vapidKey.trim())
                : new ConfiguracionPushWeb(false, null, null, null, null, null);
    }

    private static boolean lleno(String valor) {
        return valor != null && !valor.isBlank();
    }
}
