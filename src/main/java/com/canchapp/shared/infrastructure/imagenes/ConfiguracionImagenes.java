package com.canchapp.shared.infrastructure.imagenes;

import com.canchapp.shared.domain.imagenes.AlmacenamientoImagenes;
import com.canchapp.shared.infrastructure.firebase.CredencialesFirebase;
import com.google.auth.oauth2.ServiceAccountCredentials;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * Elige dónde se guardan las fotos de canchas y los comprobantes (DERCAS §2.2.2).
 * <p>
 * Con {@code CANCHAPP_FIREBASE_BUCKET} se guardan en Firebase Storage, con la cuenta de servicio de
 * {@code CANCHAPP_FIREBASE_CREDENCIALES}: es lo que se usa en los ambientes desplegados. Sin bucket, en la
 * carpeta {@code CANCHAPP_DIR_IMAGENES}: así el backend arranca en desarrollo y en las pruebas sin Firebase.
 */
@Configuration
public class ConfiguracionImagenes {

    private static final Logger LOG = LoggerFactory.getLogger(ConfiguracionImagenes.class);

    @Bean
    public AlmacenamientoImagenes almacenamientoImagenes(@Value("${canchapp.firebase.bucket:}") String bucket,
                                                         @Value("${canchapp.firebase.credenciales:}") String credenciales,
                                                         @Value("${canchapp.imagenes.directorio}") String carpeta,
                                                         RestClient.Builder http) {
        if (bucket == null || bucket.isBlank()) {
            LOG.info("Imágenes en la carpeta {} (sin CANCHAPP_FIREBASE_BUCKET)", carpeta);
            return new AlmacenamientoImagenesLocal(carpeta);
        }
        ServiceAccountCredentials cuenta = CredencialesFirebase.cargar(credenciales).orElseThrow(() ->
                new IllegalStateException("CANCHAPP_FIREBASE_BUCKET necesita CANCHAPP_FIREBASE_CREDENCIALES"));
        LOG.info("Imágenes en Firebase Storage, bucket {}", bucket.trim());
        return new AlmacenamientoImagenesFirebase(cuenta, bucket, http);
    }
}
