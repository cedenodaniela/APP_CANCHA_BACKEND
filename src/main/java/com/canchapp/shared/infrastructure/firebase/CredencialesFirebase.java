package com.canchapp.shared.infrastructure.firebase;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Lee la cuenta de servicio de Firebase que usan el push (RF-16) y el almacenamiento de imágenes
 * (DERCAS §2.2.2).
 * <p>
 * {@code CANCHAPP_FIREBASE_CREDENCIALES} acepta la ruta del JSON (desarrollo, o un «archivo secreto» de la
 * plataforma) o el contenido del JSON (plataformas que solo tienen variables de entorno). Es un secreto:
 * nunca se versiona.
 */
public final class CredencialesFirebase {

    private CredencialesFirebase() {
    }

    /**
     * @param valor la ruta del JSON o el JSON mismo; vacío si Firebase no está configurado
     * @return la cuenta de servicio, o vacío si {@code valor} está vacío
     * @throws IllegalStateException si el JSON no es de una cuenta de servicio
     */
    public static Optional<ServiceAccountCredentials> cargar(String valor) {
        if (valor == null || valor.isBlank()) {
            return Optional.empty();
        }
        String limpio = valor.trim();
        try (InputStream json = limpio.startsWith("{")
                ? new ByteArrayInputStream(limpio.getBytes(StandardCharsets.UTF_8))
                : Files.newInputStream(Path.of(limpio))) {
            GoogleCredentials credenciales = GoogleCredentials.fromStream(json);
            if (!(credenciales instanceof ServiceAccountCredentials cuenta) || cuenta.getProjectId() == null) {
                throw new IllegalStateException("CANCHAPP_FIREBASE_CREDENCIALES debe ser el JSON de una cuenta de servicio");
            }
            return Optional.of(cuenta);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer CANCHAPP_FIREBASE_CREDENCIALES", e);
        }
    }
}
