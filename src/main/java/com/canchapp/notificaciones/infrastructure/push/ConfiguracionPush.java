package com.canchapp.notificaciones.infrastructure.push;

import com.canchapp.notificaciones.application.ConfiguracionPushWeb;
import com.canchapp.notificaciones.domain.EnviadorPush;
import com.canchapp.shared.infrastructure.firebase.CredencialesFirebase;
import com.google.auth.oauth2.ServiceAccountCredentials;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import java.util.Set;

/**
 * Elige cómo se envían los push (RF-16).
 * <p>
 * Con {@code canchapp.firebase.credenciales} (la ruta o el contenido del JSON de la cuenta de servicio de Firebase, ver {@link CredencialesFirebase}) se
 * envían con FCM. Sin ella, no se envía nada y los avisos solo quedan en la pantalla «Avisos»: así el
 * backend arranca en desarrollo y en las pruebas sin un proyecto de Firebase.
 */
@Configuration
public class ConfiguracionPush {

    private static final Logger LOG = LoggerFactory.getLogger(ConfiguracionPush.class);

    @Bean
    public EnviadorPush enviadorPush(@Value("${canchapp.firebase.credenciales:}") String rutaCredenciales,
                                     @Value("${canchapp.panel.url:}") String urlPanel,
                                     RestClient.Builder http) {
        if (rutaCredenciales == null || rutaCredenciales.isBlank()) {
            LOG.info("Push apagado: falta CANCHAPP_FIREBASE_CREDENCIALES. Los avisos solo se guardan.");
            return apagado();
        }
        ServiceAccountCredentials cuenta = CredencialesFirebase.cargar(rutaCredenciales).orElseThrow();
        LOG.info("Push con Firebase Cloud Messaging, proyecto {}", cuenta.getProjectId());
        return new EnviadorPushFcm(cuenta, cuenta.getProjectId(), urlPanel, http);
    }

    /** Lo que el panel necesita para las notificaciones del navegador (DERCAS 0.9). */
    @Bean
    public ConfiguracionPushWeb configuracionPushWeb(EnviadorPush enviador,
                                                     @Value("${canchapp.firebase.web.api-key:}") String apiKey,
                                                     @Value("${canchapp.firebase.web.project-id:}") String proyecto,
                                                     @Value("${canchapp.firebase.web.sender-id:}") String remitente,
                                                     @Value("${canchapp.firebase.web.app-id:}") String app,
                                                     @Value("${canchapp.firebase.web.vapid:}") String vapid) {
        ConfiguracionPushWeb web = ConfiguracionPushWeb.de(enviador.activo(), apiKey, proyecto, remitente, app, vapid);
        LOG.info(web.activa() ? "Notificaciones del navegador disponibles para el panel"
                : "Notificaciones del navegador apagadas: faltan CANCHAPP_FIREBASE_WEB_* o el push");
        return web;
    }

    /** No envía nada: los avisos quedan guardados y se ven en la app. */
    static EnviadorPush apagado() {
        return new EnviadorPush() {
            @Override
            public Set<String> enviar(java.util.List<String> tokens, com.canchapp.notificaciones.domain.Aviso aviso) {
                return Set.of();
            }

            @Override
            public boolean activo() {
                return false;
            }
        };
    }
}
