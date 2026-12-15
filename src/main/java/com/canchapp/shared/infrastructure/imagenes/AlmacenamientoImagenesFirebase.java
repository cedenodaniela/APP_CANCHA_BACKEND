package com.canchapp.shared.infrastructure.imagenes;

import com.canchapp.shared.domain.imagenes.AlmacenamientoImagenes;
import com.google.auth.oauth2.GoogleCredentials;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Guarda las imágenes WebP en Firebase Storage (DERCAS §2.2.2, RNF-07), con la API JSON de Cloud Storage.
 * <p>
 * Es el adaptador de los ambientes desplegados: las plataformas administradas no conservan los archivos
 * del contenedor entre despliegues, así que las fotos de canchas y los comprobantes no pueden quedarse en
 * una carpeta. El bucket es privado: las imágenes solo salen por los endpoints autenticados del backend
 * (RNF-03), nunca con una URL pública.
 * <p>
 * Usa la misma cuenta de servicio que el push y llama a la API por HTTP, sin el SDK de firebase-admin
 * (que traería Firestore y gRPC que el backend no necesita).
 */
public class AlmacenamientoImagenesFirebase implements AlmacenamientoImagenes {

    private static final String ALCANCE = "https://www.googleapis.com/auth/devstorage.read_write";
    private static final String API = "https://storage.googleapis.com";
    /** Carpeta del bucket donde viven las imágenes de CanchApp. */
    static final String CARPETA = "imagenes/";
    private static final Pattern FORMATO_CLAVE = Pattern.compile("^[0-9a-f-]{36}\\.webp$");

    private final Supplier<String> tokenDeAcceso;
    private final String bucket;
    private final RestClient http;

    public AlmacenamientoImagenesFirebase(GoogleCredentials credenciales, String bucket, RestClient.Builder http) {
        this(accesoCon(credenciales.createScoped(List.of(ALCANCE))), bucket, http);
    }

    /** Para las pruebas: el token de acceso se entrega ya resuelto. */
    AlmacenamientoImagenesFirebase(Supplier<String> tokenDeAcceso, String bucket, RestClient.Builder http) {
        this.tokenDeAcceso = tokenDeAcceso;
        this.bucket = bucket.trim().replaceFirst("^gs://", "");
        this.http = http.build();
    }

    @Override
    public String guardar(byte[] webp) {
        String clave = UUID.randomUUID() + ".webp";
        http.post()
                .uri(URI.create(API + "/upload/storage/v1/b/" + bucket + "/o?uploadType=media&name=" + nombreCodificado(clave)))
                .header("Authorization", "Bearer " + tokenDeAcceso.get())
                .contentType(MediaType.parseMediaType("image/webp"))
                .body(webp)
                .retrieve()
                .toBodilessEntity();
        return clave;
    }

    @Override
    public Optional<byte[]> leer(String clave) {
        if (!valida(clave)) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(http.get()
                    .uri(URI.create(objeto(clave) + "?alt=media"))
                    .header("Authorization", "Bearer " + tokenDeAcceso.get())
                    .retrieve()
                    .body(byte[].class));
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                return Optional.empty();
            }
            throw e;
        }
    }

    @Override
    public void eliminar(String clave) {
        if (!valida(clave)) {
            return;
        }
        try {
            http.delete()
                    .uri(URI.create(objeto(clave)))
                    .header("Authorization", "Bearer " + tokenDeAcceso.get())
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            // Una foto vieja que no se pudo borrar no debe impedir guardar la nueva.
        }
    }

    private String objeto(String clave) {
        return API + "/storage/v1/b/" + bucket + "/o/" + nombreCodificado(clave);
    }

    /** La clave ya es un UUID validado: solo hay que codificar la barra de la carpeta. */
    private static String nombreCodificado(String clave) {
        return CARPETA.replace("/", "%2F") + clave;
    }

    private static boolean valida(String clave) {
        return clave != null && FORMATO_CLAVE.matcher(clave).matches();
    }

    private static Supplier<String> accesoCon(GoogleCredentials credenciales) {
        return () -> {
            try {
                credenciales.refreshIfExpired();
                return credenciales.getAccessToken().getTokenValue();
            } catch (IOException e) {
                throw new UncheckedIOException("No se pudo obtener el acceso a Firebase Storage", e);
            }
        };
    }
}
