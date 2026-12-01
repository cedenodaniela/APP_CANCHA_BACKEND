package com.canchapp.notificaciones.infrastructure.push;

import com.canchapp.notificaciones.domain.EnviadorPush;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/**
 * Elige cómo se envían los push (RF-16).
 * <p>
 * Con {@code canchapp.firebase.credenciales} (la ruta del JSON de la cuenta de servicio de Firebase) se
 * envían con FCM. Sin ella, no se envía nada y los avisos solo quedan en la pantalla «Avisos»: así el
 * backend arranca en desarrollo y en las pruebas sin un proyecto de Firebase.
 */
@Configuration
public class ConfiguracionPush {

    private static final Logger LOG = LoggerFactory.getLogger(ConfiguracionPush.class);

    @Bean
    public EnviadorPush enviadorPush(@Value("${canchapp.firebase.credenciales:}") String rutaCredenciales,
                                     RestClient.Builder http) {
        if (rutaCredenciales == null || rutaCredenciales.isBlank()) {
            LOG.info("Push apagado: falta CANCHAPP_FIREBASE_CREDENCIALES. Los avisos solo se guardan.");
            return apagado();
        }
        try (InputStream json = Files.newInputStream(Path.of(rutaCredenciales.trim()))) {
            GoogleCredentials credenciales = GoogleCredentials.fromStream(json);
            if (!(credenciales instanceof ServiceAccountCredentials cuenta) || cuenta.getProjectId() == null) {
                throw new IllegalStateException("CANCHAPP_FIREBASE_CREDENCIALES debe ser el JSON de una cuenta de servicio");
            }
            LOG.info("Push con Firebase Cloud Messaging, proyecto {}", cuenta.getProjectId());
            return new EnviadorPushFcm(credenciales, cuenta.getProjectId(), http);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer CANCHAPP_FIREBASE_CREDENCIALES", e);
        }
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
