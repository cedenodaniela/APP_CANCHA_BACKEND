package com.canchapp.notificaciones.infrastructure;

import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.DispositivoRepository;
import com.canchapp.notificaciones.domain.EnviadorPush;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.notificaciones.infrastructure.push.EnviadorPushFcm;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatusCode;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Notificaciones · envío push (RF-16)")
class DespachadorPushTest {

    private static final Aviso AVISO = new Aviso(7L, 9L, TipoAviso.PAGO_APROBADO, "Pago aprobado",
            "Tu reserva quedó pagada.", Instant.parse("2026-11-28T15:00:00Z"));

    private EnviadorPush enviador;
    private DispositivoRepository dispositivos;
    private DespachadorPush despachador;

    @BeforeEach
    void preparar() {
        enviador = mock(EnviadorPush.class);
        dispositivos = mock(DispositivoRepository.class);
        when(enviador.activo()).thenReturn(true);
        despachador = new DespachadorPush(enviador, dispositivos);
    }

    @Test
    @DisplayName("dados dos celulares del usuario, cuando se envía, entonces se borran los tokens que FCM da por inválidos")
    void borraInvalidos() {
        when(dispositivos.tokensDe(7L)).thenReturn(List.of("bueno", "viejo"));
        when(enviador.enviar(List.of("bueno", "viejo"), AVISO)).thenReturn(Set.of("viejo"));

        despachador.enviar(AVISO);

        verify(dispositivos).eliminarTokens(Set.of("viejo"));
    }

    @Test
    @DisplayName("dado un usuario sin celulares registrados, cuando se envía, entonces no se llama a FCM")
    void sinCelulares() {
        when(dispositivos.tokensDe(7L)).thenReturn(List.of());

        despachador.enviar(AVISO);

        verify(enviador, never()).enviar(any(), any());
    }

    @Test
    @DisplayName("dado que FCM falla, cuando se envía, entonces el error no se propaga: el aviso ya quedó guardado")
    void fallaNoSePropaga() {
        when(dispositivos.tokensDe(7L)).thenReturn(List.of("bueno"));
        when(enviador.enviar(any(), any())).thenThrow(new IllegalStateException("sin red"));

        assertThatCode(() -> despachador.enviar(AVISO)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("dado un servidor sin Firebase, cuando se programa un aviso, entonces ni se buscan los tokens")
    void apagado() {
        when(enviador.activo()).thenReturn(false);

        despachador.programar(AVISO);

        verifyNoInteractions(dispositivos);
    }

    @Test
    @DisplayName("dado un aviso de una reserva, cuando se arma el mensaje FCM, entonces lleva título, texto, tipo, reserva y el canal de Android")
    @SuppressWarnings("unchecked")
    void mensajeFcm() {
        Map<String, Object> m = EnviadorPushFcm.mensajeDe("tok", AVISO);

        assertThat(m).containsEntry("token", "tok");
        assertThat((Map<String, String>) m.get("notification")).containsEntry("title", "Pago aprobado");
        assertThat((Map<String, String>) m.get("data")).containsEntry("tipo", "PAGO_APROBADO").containsEntry("reservaId", "9");
        assertThat((Map<String, Object>) ((Map<String, Object>) m.get("android")).get("notification"))
                .containsEntry("channel_id", "avisos");
    }

    @Test
    @DisplayName("dado el panel con HTTPS, cuando se arma el mensaje FCM, entonces el navegador abre la bandeja de avisos (DERCAS 0.9)")
    @SuppressWarnings("unchecked")
    void mensajeWebPush() {
        Map<String, Object> m = EnviadorPushFcm.mensajeDe("tok", AVISO, "https://panel.canchapp.test/");

        Map<String, Object> web = (Map<String, Object>) m.get("webpush");
        assertThat((Map<String, String>) web.get("fcm_options")).containsEntry("link", "https://panel.canchapp.test/avisos");
        assertThat(m).containsKey("android");
        // FCM rechaza enlaces sin HTTPS: sin dirección o con HTTP no se agrega.
        assertThat(EnviadorPushFcm.mensajeDe("tok", AVISO, "http://localhost:4200")).doesNotContainKey("webpush");
        assertThat(EnviadorPushFcm.mensajeDe("tok", AVISO, null)).doesNotContainKey("webpush");
    }

    @Test
    @DisplayName("dada la respuesta de FCM, cuando el token no está registrado, entonces se da por inválido; si es otro error, no")
    void tokenInvalido() {
        assertThat(EnviadorPushFcm.esTokenInvalido(HttpStatusCode.valueOf(404), "{\"error\":{\"status\":\"NOT_FOUND\"}}")).isTrue();
        assertThat(EnviadorPushFcm.esTokenInvalido(HttpStatusCode.valueOf(400), "UNREGISTERED")).isTrue();
        assertThat(EnviadorPushFcm.esTokenInvalido(HttpStatusCode.valueOf(500), "INTERNAL")).isFalse();
        assertThat(EnviadorPushFcm.esTokenInvalido(HttpStatusCode.valueOf(401), "UNAUTHENTICATED")).isFalse();
    }
}
