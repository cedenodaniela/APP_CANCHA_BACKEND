package com.canchapp.shared.infrastructure.tiemporeal;

import com.canchapp.shared.infrastructure.seguridad.ConfiguracionSeguridad;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import java.security.Principal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("RNF-14 · Autorización de las tramas STOMP")
class AutorizacionStompTest {

    private static final String TOKEN_CLIENTE = "token-cliente";
    private static final String TOKEN_ADMIN = "token-admin";

    private final JwtDecoder decodificador = token -> switch (token) {
        case TOKEN_CLIENTE -> jwt("7", "CLIENTE");
        case TOKEN_ADMIN -> jwt("1", "ADMINISTRADOR");
        default -> throw new BadJwtException("firma inválida");
    };

    private final AutorizacionStomp autorizacion =
            new AutorizacionStomp(decodificador, ConfiguracionSeguridad.convertidorRoles());

    @Test
    @DisplayName("dado un CONNECT con token válido, entonces el usuario de la conexión es el id del token")
    void conectaConToken() {
        Message<?> resultado = autorizacion.preSend(connect("Bearer " + TOKEN_CLIENTE), null);

        Principal usuario = StompHeaderAccessor.wrap(resultado).getUser();
        assertThat(usuario).isNotNull();
        assertThat(usuario.getName()).isEqualTo("7");
    }

    @Test
    @DisplayName("dado un CONNECT sin token o con token inválido, entonces se rechaza")
    void rechazaSinToken() {
        assertThatThrownBy(() -> autorizacion.preSend(connect(null), null))
                .isInstanceOf(MessageDeliveryException.class).hasMessage(AutorizacionStomp.SIN_SESION);
        assertThatThrownBy(() -> autorizacion.preSend(connect("Bearer otro"), null))
                .isInstanceOf(MessageDeliveryException.class).hasMessage(AutorizacionStomp.SIN_SESION);
        assertThatThrownBy(() -> autorizacion.preSend(connect(TOKEN_CLIENTE), null))
                .isInstanceOf(MessageDeliveryException.class);
    }

    @Test
    @DisplayName("dado un cliente, cuando se suscribe a la disponibilidad o a sus reservas, entonces se permite")
    void clienteEscuchaLoSuyo() {
        UsernamePasswordAuthenticationToken cliente = usuario("7", "ROLE_CLIENTE");

        autorizacion.preSend(subscribe(cliente, DestinosTiempoReal.DISPONIBILIDAD), null);
        autorizacion.preSend(subscribe(cliente, DestinosTiempoReal.SUSCRIPCION_RESERVAS_PROPIAS), null);
    }

    @Test
    @DisplayName("dado un cliente, cuando se suscribe al canal de administración u otro destino, entonces se rechaza")
    void clienteNoEscuchaAdministracion() {
        UsernamePasswordAuthenticationToken cliente = usuario("7", "ROLE_CLIENTE");

        assertThatThrownBy(() -> autorizacion.preSend(
                subscribe(cliente, DestinosTiempoReal.ADMINISTRACION_RESERVAS), null))
                .isInstanceOf(MessageDeliveryException.class).hasMessage(AutorizacionStomp.SIN_PERMISO);
        assertThatThrownBy(() -> autorizacion.preSend(subscribe(cliente, "/user/8/queue/reservas"), null))
                .isInstanceOf(MessageDeliveryException.class);
        assertThatThrownBy(() -> autorizacion.preSend(subscribe(cliente, "/topic/otro"), null))
                .isInstanceOf(MessageDeliveryException.class);
    }

    @Test
    @DisplayName("dado un administrador, cuando se suscribe al canal de administración, entonces se permite")
    void administradorEscuchaAdministracion() {
        autorizacion.preSend(subscribe(usuario("1", "ROLE_ADMINISTRADOR"),
                DestinosTiempoReal.ADMINISTRACION_RESERVAS), null);
    }

    @Test
    @DisplayName("dada una suscripción sin conexión autenticada, entonces se rechaza")
    void suscripcionSinSesion() {
        assertThatThrownBy(() -> autorizacion.preSend(subscribe(null, DestinosTiempoReal.DISPONIBILIDAD), null))
                .isInstanceOf(MessageDeliveryException.class).hasMessage(AutorizacionStomp.SIN_SESION);
    }

    @Test
    @DisplayName("dado un SEND del cliente, entonces se rechaza: los cambios van por la API REST")
    void noSePermiteEnviar() {
        StompHeaderAccessor cabeceras = StompHeaderAccessor.create(StompCommand.SEND);
        cabeceras.setDestination("/app/reservas");
        cabeceras.setUser(usuario("1", "ROLE_ADMINISTRADOR"));
        cabeceras.setLeaveMutable(true);
        Message<byte[]> mensaje = MessageBuilder.createMessage(new byte[0], cabeceras.getMessageHeaders());

        assertThatThrownBy(() -> autorizacion.preSend(mensaje, null)).isInstanceOf(MessageDeliveryException.class);
    }

    private static Jwt jwt(String id, String rol) {
        return Jwt.withTokenValue("t").header("alg", "HS256").subject(id).claim("rol", rol)
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
    }

    private static UsernamePasswordAuthenticationToken usuario(String id, String rol) {
        return UsernamePasswordAuthenticationToken.authenticated(id, null, List.of(new SimpleGrantedAuthority(rol)));
    }

    private static Message<byte[]> connect(String autorizacionCabecera) {
        StompHeaderAccessor cabeceras = StompHeaderAccessor.create(StompCommand.CONNECT);
        if (autorizacionCabecera != null) {
            cabeceras.addNativeHeader("Authorization", autorizacionCabecera);
        }
        cabeceras.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], cabeceras.getMessageHeaders());
    }

    private static Message<byte[]> subscribe(Principal usuario, String destino) {
        StompHeaderAccessor cabeceras = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        cabeceras.setDestination(destino);
        cabeceras.setSubscriptionId("s-1");
        cabeceras.setUser(usuario);
        cabeceras.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], cabeceras.getMessageHeaders());
    }
}
