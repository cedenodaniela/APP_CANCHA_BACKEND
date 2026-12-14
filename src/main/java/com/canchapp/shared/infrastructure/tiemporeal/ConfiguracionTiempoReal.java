package com.canchapp.shared.infrastructure.tiemporeal;

import com.canchapp.shared.infrastructure.seguridad.ConfiguracionSeguridad;
import com.canchapp.shared.infrastructure.seguridad.PropiedadesSeguridad;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * Canal de tiempo real por WebSocket con STOMP (RNF-14): mientras el panel o la app están abiertos,
 * un cambio de reserva o de comprobante les llega en menos de 5 segundos y recargan lo que muestran.
 * <p>
 * Va en {@code shared} porque lo usan varios módulos y no tiene reglas de negocio: solo transporta
 * avisos. Usa el broker simple en memoria de Spring, suficiente para una sola instancia del backend.
 * <ul>
 *   <li>Se conecta en {@code /ws}, con WebSocket puro (sin SockJS), desde los mismos orígenes que CORS
 *       permite para la API. La app Android no manda {@code Origin}, así que no la afecta.</li>
 *   <li>Latido cada 10 s en los dos sentidos: así el cliente detecta una conexión caída y reconecta.</li>
 *   <li>{@link AutorizacionStomp} valida el JWT y los destinos.</li>
 * </ul>
 *
 * @see DestinosTiempoReal
 */
@Configuration
@EnableWebSocketMessageBroker
public class ConfiguracionTiempoReal implements WebSocketMessageBrokerConfigurer {

    private static final long LATIDO_MS = 10_000;

    private final PropiedadesSeguridad propiedades;
    private final JwtDecoder decodificador;
    private final TaskScheduler programador;

    /**
     * @param programador el que crea el propio soporte de STOMP; se pide perezoso porque se crea después
     *                    de esta configuración
     */
    public ConfiguracionTiempoReal(PropiedadesSeguridad propiedades, JwtDecoder decodificador,
                                   @Lazy @Qualifier("messageBrokerTaskScheduler") TaskScheduler programador) {
        this.propiedades = propiedades;
        this.decodificador = decodificador;
        this.programador = programador;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registro) {
        registro.addEndpoint(DestinosTiempoReal.ENDPOINT)
                .setAllowedOrigins(propiedades.corsOrigenes().toArray(String[]::new));
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registro) {
        registro.enableSimpleBroker("/topic", "/queue")
                .setHeartbeatValue(new long[]{LATIDO_MS, LATIDO_MS})
                .setTaskScheduler(programador);
        registro.setApplicationDestinationPrefixes("/app");
        registro.setUserDestinationPrefix("/user");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registro) {
        registro.interceptors(new AutorizacionStomp(decodificador, ConfiguracionSeguridad.convertidorRoles()));
    }
}
