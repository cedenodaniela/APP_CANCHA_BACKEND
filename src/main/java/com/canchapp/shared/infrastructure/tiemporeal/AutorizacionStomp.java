package com.canchapp.shared.infrastructure.tiemporeal;

import org.springframework.core.convert.converter.Converter;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.security.Principal;

/**
 * Autoriza cada trama STOMP que llega de un cliente (RNF-14 con la seguridad de RNF-02 y RNF-12).
 * <ul>
 *   <li>{@code CONNECT} exige {@code Authorization: Bearer <jwt>}, el mismo token de la API. El nombre
 *       del usuario de la conexión es el id del usuario ({@code sub}), que es el que usan los destinos
 *       {@code /user/...}.</li>
 *   <li>{@code SUBSCRIBE} solo a los destinos de {@link DestinosTiempoReal}; los de administración
 *       exigen el rol {@code ADMINISTRADOR}.</li>
 *   <li>{@code SEND} no se permite: el canal es solo de avisos del servidor; los cambios se hacen por
 *       la API REST, que aplica las reglas de negocio.</li>
 * </ul>
 * Una trama rechazada hace que el servidor responda con {@code ERROR} y cierre la conexión.
 */
public class AutorizacionStomp implements ChannelInterceptor {

    static final String SIN_SESION = "Debes iniciar sesión para continuar.";
    static final String SIN_PERMISO = "No tienes permiso para escuchar ese canal.";
    private static final String PREFIJO_BEARER = "Bearer ";
    private static final String ROL_ADMINISTRADOR = "ROLE_ADMINISTRADOR";

    private final JwtDecoder decodificador;
    private final Converter<Jwt, AbstractAuthenticationToken> convertidor;

    public AutorizacionStomp(JwtDecoder decodificador, Converter<Jwt, AbstractAuthenticationToken> convertidor) {
        this.decodificador = decodificador;
        this.convertidor = convertidor;
    }

    @Override
    public Message<?> preSend(Message<?> mensaje, MessageChannel canal) {
        StompHeaderAccessor cabeceras = MessageHeaderAccessor.getAccessor(mensaje, StompHeaderAccessor.class);
        if (cabeceras == null || cabeceras.getCommand() == null) {
            return mensaje;
        }
        StompCommand comando = cabeceras.getCommand();
        if (comando == StompCommand.CONNECT) {
            cabeceras.setUser(autenticar(cabeceras.getFirstNativeHeader("Authorization")));
        } else if (comando == StompCommand.SUBSCRIBE) {
            autorizarSuscripcion(cabeceras.getUser(), cabeceras.getDestination());
        } else if (comando == StompCommand.SEND) {
            throw new MessageDeliveryException(SIN_PERMISO);
        }
        return mensaje;
    }

    private Authentication autenticar(String cabecera) {
        if (cabecera == null || !cabecera.startsWith(PREFIJO_BEARER)) {
            throw new MessageDeliveryException(SIN_SESION);
        }
        try {
            Jwt jwt = decodificador.decode(cabecera.substring(PREFIJO_BEARER.length()).trim());
            AbstractAuthenticationToken autenticacion = convertidor.convert(jwt);
            if (autenticacion == null) {
                throw new MessageDeliveryException(SIN_SESION);
            }
            return autenticacion;
        } catch (JwtException e) {
            throw new MessageDeliveryException(SIN_SESION);
        }
    }

    private static void autorizarSuscripcion(Principal usuario, String destino) {
        if (!(usuario instanceof Authentication autenticacion) || !autenticacion.isAuthenticated()) {
            throw new MessageDeliveryException(SIN_SESION);
        }
        if (DestinosTiempoReal.DISPONIBILIDAD.equals(destino)
                || DestinosTiempoReal.SUSCRIPCION_RESERVAS_PROPIAS.equals(destino)
                || DestinosTiempoReal.SUSCRIPCION_AVISOS_PROPIOS.equals(destino)) {
            return;
        }
        if (destino != null && destino.startsWith(DestinosTiempoReal.PREFIJO_ADMINISTRACION)
                && esAdministrador(autenticacion)) {
            return;
        }
        throw new MessageDeliveryException(SIN_PERMISO);
    }

    private static boolean esAdministrador(Authentication autenticacion) {
        return autenticacion.getAuthorities().stream().anyMatch(a -> ROL_ADMINISTRADOR.equals(a.getAuthority()));
    }
}
