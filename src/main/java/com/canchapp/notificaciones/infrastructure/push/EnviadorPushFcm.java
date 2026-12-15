package com.canchapp.notificaciones.infrastructure.push;

import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.EnviadorPush;
import com.google.auth.oauth2.GoogleCredentials;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Envía los avisos con la API HTTP v1 de Firebase Cloud Messaging (RF-16).
 * <p>
 * Se autentica con la cuenta de servicio del proyecto de Firebase (un JSON que nunca va en Git). El
 * mensaje lleva título y texto para que Android lo muestre aunque la app esté cerrada, y en {@code data}
 * el tipo y la reserva, para que la app abra la pantalla que corresponde.
 *
 * @see <a href="https://firebase.google.com/docs/cloud-messaging/send-message">FCM · enviar mensajes</a>
 */
public class EnviadorPushFcm implements EnviadorPush {

    private static final Logger LOG = LoggerFactory.getLogger(EnviadorPushFcm.class);
    private static final String ALCANCE = "https://www.googleapis.com/auth/firebase.messaging";
    /** Canal de notificaciones que crea la app Android. */
    static final String CANAL_ANDROID = "avisos";

    private final GoogleCredentials credenciales;
    private final RestClient http;
    private final String url;
    private final String urlPanel;

    /**
     * @param urlPanel dirección HTTPS del panel web: al tocar la notificación del navegador se abre su
     *                 bandeja de avisos. Vacía, el navegador abre el panel que la registró.
     */
    public EnviadorPushFcm(GoogleCredentials credenciales, String proyectoId, String urlPanel,
                           RestClient.Builder http) {
        this.credenciales = credenciales.createScoped(List.of(ALCANCE));
        this.http = http.build();
        this.url = "https://fcm.googleapis.com/v1/projects/" + proyectoId + "/messages:send";
        this.urlPanel = urlPanel;
    }

    @Override
    public Set<String> enviar(List<String> tokens, Aviso aviso) {
        String acceso = tokenDeAcceso();
        Set<String> invalidos = new HashSet<>();
        for (String token : tokens) {
            try {
                http.post().uri(url)
                        .header("Authorization", "Bearer " + acceso)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("message", mensajeDe(token, aviso, urlPanel)))
                        .retrieve()
                        .toBodilessEntity();
            } catch (RestClientResponseException e) {
                if (esTokenInvalido(e.getStatusCode(), e.getResponseBodyAsString())) {
                    invalidos.add(token);
                } else {
                    LOG.warn("FCM respondió {} al enviar el aviso {}", e.getStatusCode().value(), aviso.tipo());
                }
            }
        }
        return invalidos;
    }

    /** 404 UNREGISTERED: la app se desinstaló o el token venció. 400 con el token mal formado. */
    public static boolean esTokenInvalido(HttpStatusCode estado, String cuerpo) {
        return estado.value() == 404
                || (estado.value() == 400 && cuerpo != null && cuerpo.contains("registration token"))
                || (cuerpo != null && cuerpo.contains("UNREGISTERED"));
    }

    public static Map<String, Object> mensajeDe(String token, Aviso aviso) {
        return mensajeDe(token, aviso, null);
    }

    /**
     * El mismo mensaje sirve para la app y para el navegador: FCM usa {@code android} con un celular y
     * {@code webpush} con un navegador (DERCAS 0.9). El enlace solo se agrega si el panel tiene HTTPS,
     * como exige FCM.
     */
    public static Map<String, Object> mensajeDe(String token, Aviso aviso, String urlPanel) {
        Map<String, String> datos = new LinkedHashMap<>();
        datos.put("tipo", aviso.tipo().name());
        if (aviso.reservaId() != null) {
            datos.put("reservaId", aviso.reservaId().toString());
        }
        Map<String, Object> mensaje = new LinkedHashMap<>();
        mensaje.put("token", token);
        mensaje.put("notification", Map.of("title", aviso.titulo(), "body", aviso.mensaje()));
        mensaje.put("data", datos);
        mensaje.put("android", Map.of("priority", "high", "notification", Map.of("channel_id", CANAL_ANDROID)));
        if (urlPanel != null && urlPanel.trim().startsWith("https://")) {
            String panel = urlPanel.trim().replaceAll("/+$", "");
            mensaje.put("webpush", Map.of(
                    "notification", Map.of("icon", panel + "/favicon.ico"),
                    "fcm_options", Map.of("link", panel + "/avisos")));
        }
        return mensaje;
    }

    private String tokenDeAcceso() {
        try {
            credenciales.refreshIfExpired();
            return credenciales.getAccessToken().getTokenValue();
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo autenticar con Firebase", e);
        }
    }
}
