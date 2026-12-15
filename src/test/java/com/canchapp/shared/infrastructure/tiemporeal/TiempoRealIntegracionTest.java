package com.canchapp.shared.infrastructure.tiemporeal;

import com.canchapp.horarios.application.CrearBloqueoUseCase;
import com.canchapp.horarios.application.EliminarBloqueoUseCase;
import com.canchapp.horarios.domain.Bloqueo;
import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.reservas.application.ReservarCanchaUseCase;
import com.canchapp.reservas.domain.HorarioOcupadoException;
import com.canchapp.reservas.domain.Reserva;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.lang.reflect.Type;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RNF-14 de punta a punta: un cliente STOMP real se conecta a {@code /ws} con su JWT y recibe el aviso
 * cuando una reserva se guarda en PostgreSQL.
 * <p>
 * Levanta PostgreSQL con Testcontainers; si la máquina no tiene Docker, la prueba se omite.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "canchapp.seguridad.jwt-secreto=clave-de-prueba-de-al-menos-32-caracteres!!",
        "spring.datasource.username=canchapp",
        "spring.datasource.password=canchapp",
        "canchapp.admin-inicial.email=",
        "canchapp.admin-inicial.contrasena=",
        "canchapp.tareas.activas=false"
})
@DisplayName("RNF-14 · Tiempo real por WebSocket (STOMP)")
class TiempoRealIntegracionTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> BASE = new PostgreSQLContainer<>("postgres:15-alpine");

    /** Cancha 1, sembrada por V4. */
    private static final Long CANCHA = 1L;
    /** RNF-14 pide menos de 5 segundos. */
    private static final long ESPERA_S = 5;

    @LocalServerPort
    private int puerto;
    @Autowired
    private JwtEncoder emisor;
    @Autowired
    private ReservarCanchaUseCase reservar;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private CrearBloqueoUseCase crearBloqueo;
    @Autowired
    private EliminarBloqueoUseCase eliminarBloqueo;
    @Autowired
    private SimpUserRegistry usuariosConectados;
    @Autowired
    private Notificador notificador;

    private WebSocketStompClient stomp;
    private final List<StompSession> sesiones = new ArrayList<>();
    private Long cliente;
    private Long otroCliente;
    private Long administrador;

    @BeforeEach
    void preparar() {
        jdbc.update("DELETE FROM aviso");
        jdbc.update("DELETE FROM reserva");
        jdbc.update("DELETE FROM usuario WHERE email LIKE 'tiemporeal%'");
        cliente = crearCliente("tiemporeal1@canchapp.test");
        otroCliente = crearCliente("tiemporeal2@canchapp.test");
        administrador = jdbc.queryForObject("INSERT INTO usuario (nombre, apellido, email, password, rol)"
                + " VALUES ('Admin', 'Prueba', 'tiemporeal-admin@canchapp.test', 'x', 'ADMINISTRADOR') RETURNING id",
                Long.class);
        stomp = new WebSocketStompClient(new StandardWebSocketClient());
        stomp.setMessageConverter(new MappingJackson2MessageConverter());
    }

    @AfterEach
    void cerrar() {
        for (StompSession sesion : sesiones) {
            try {
                sesion.disconnect();
            } catch (RuntimeException yaCerrada) {
                // El servidor ya cerró esta conexión (la suscripción rechazada).
            }
        }
        stomp.stop();
    }

    @Test
    @DisplayName("dada una reserva nueva, entonces el administrador, el dueño y la disponibilidad reciben el aviso, y otro cliente no")
    void avisaAlCrearReserva() throws Exception {
        StompSession admin = conectar(token(administrador, "ADMINISTRADOR"));
        StompSession dueno = conectar(token(cliente, "CLIENTE"));
        StompSession otro = conectar(token(otroCliente, "CLIENTE"));
        BlockingQueue<Map<String, Object>> deAdmin = suscribir(admin, DestinosTiempoReal.ADMINISTRACION_RESERVAS);
        BlockingQueue<Map<String, Object>> delDueno = suscribir(dueno, DestinosTiempoReal.SUSCRIPCION_RESERVAS_PROPIAS);
        BlockingQueue<Map<String, Object>> delOtro = suscribir(otro, DestinosTiempoReal.SUSCRIPCION_RESERVAS_PROPIAS);
        BlockingQueue<Map<String, Object>> disponibilidad = suscribir(otro, DestinosTiempoReal.DISPONIBILIDAD);
        esperarSuscripciones(4);

        LocalDate manana = LocalDate.now(ZoneId.of("America/Guayaquil")).plusDays(1);
        Reserva reserva = reservar.reservar(cliente, CANCHA, manana, List.of("20:00", "21:00")).reserva();

        Map<String, Object> aviso = deAdmin.poll(ESPERA_S, TimeUnit.SECONDS);
        assertThat(aviso).isNotNull();
        assertThat(aviso.get("reservaId")).isEqualTo(reserva.getId().intValue());
        assertThat(aviso).containsEntry("canchaId", CANCHA.intValue())
                .containsEntry("fecha", manana.toString())
                .containsEntry("estado", reserva.getEstado().name());
        assertThat(delDueno.poll(ESPERA_S, TimeUnit.SECONDS)).isEqualTo(aviso);
        assertThat(disponibilidad.poll(ESPERA_S, TimeUnit.SECONDS))
                .containsEntry("canchaId", CANCHA.intValue())
                .containsEntry("fecha", manana.toString())
                .doesNotContainKey("reservaId");
        assertThat(delOtro.poll(1, TimeUnit.SECONDS)).isNull();

        // Un intento sobre el mismo horario se deshace (RN-04): nadie recibe un aviso por él.
        assertThatThrownBy(() -> reservar.reservar(otroCliente, CANCHA, manana, List.of("20:00", "21:00")))
                .isInstanceOf(HorarioOcupadoException.class);
        assertThat(deAdmin.poll(1, TimeUnit.SECONDS)).isNull();
    }

    @Test
    @DisplayName("dado un aviso nuevo para el administrador, entonces le llega en vivo con su id, y a un cliente no (RF-16, DERCAS 0.9)")
    void avisoEnVivo() throws Exception {
        StompSession admin = conectar(token(administrador, "ADMINISTRADOR"));
        StompSession otro = conectar(token(cliente, "CLIENTE"));
        BlockingQueue<Map<String, Object>> delAdmin = suscribir(admin, DestinosTiempoReal.SUSCRIPCION_AVISOS_PROPIOS);
        BlockingQueue<Map<String, Object>> delCliente = suscribir(otro, DestinosTiempoReal.SUSCRIPCION_AVISOS_PROPIOS);
        esperarSuscripciones(2);

        notificador.notificar(new Aviso(administrador, null, TipoAviso.RESERVA_POR_CERRAR, "Reserva por cerrar",
                "Cancha 1 terminó sin pago registrado.", Instant.now()));

        Map<String, Object> aviso = delAdmin.poll(ESPERA_S, TimeUnit.SECONDS);
        assertThat(aviso).isNotNull()
                .containsEntry("tipo", "RESERVA_POR_CERRAR")
                .containsEntry("titulo", "Reserva por cerrar")
                .containsEntry("leido", false);
        Long id = jdbc.queryForObject("SELECT id FROM aviso WHERE usuario_id = ?", Long.class, administrador);
        assertThat(((Number) aviso.get("id")).longValue()).isEqualTo(id);
        assertThat(delCliente.poll(1, TimeUnit.SECONDS)).isNull();
    }

    @Test
    @DisplayName("dado un bloqueo de todo el complejo, cuando se crea y se quita, entonces la disponibilidad recibe los dos avisos")
    void avisaAlCambiarBloqueos() throws Exception {
        StompSession sesion = conectar(token(cliente, "CLIENTE"));
        BlockingQueue<Map<String, Object>> disponibilidad = suscribir(sesion, DestinosTiempoReal.DISPONIBILIDAD);
        esperarSuscripciones(1);
        LocalDate dia = LocalDate.now(ZoneId.of("America/Guayaquil")).plusDays(2);

        Bloqueo bloqueo = crearBloqueo.ejecutar(
                new CrearBloqueoUseCase.DatosBloqueo(null, dia, "10:00", "12:00", "Mantenimiento"), false);
        Map<String, Object> alCrear = disponibilidad.poll(ESPERA_S, TimeUnit.SECONDS);
        eliminarBloqueo.ejecutar(bloqueo.id());
        Map<String, Object> alQuitar = disponibilidad.poll(ESPERA_S, TimeUnit.SECONDS);

        assertThat(alCrear).containsEntry("fecha", dia.toString()).containsEntry("canchaId", null);
        assertThat(alQuitar).isEqualTo(alCrear);
    }

    @Test
    @DisplayName("dada una conexión sin token o con token inválido, entonces el servidor la rechaza")
    void rechazaSinToken() {
        assertThatThrownBy(() -> conectar(null)).isInstanceOf(ExecutionException.class);
        assertThatThrownBy(() -> conectar("token-falso")).isInstanceOf(ExecutionException.class);
    }

    @Test
    @DisplayName("dado un cliente, cuando se suscribe al canal de administración, entonces el servidor lo rechaza")
    void clienteNoEscuchaAdministracion() throws Exception {
        CompletableFuture<String> error = new CompletableFuture<>();
        StompSession sesion = conectar(token(cliente, "CLIENTE"), error);

        sesion.subscribe(DestinosTiempoReal.ADMINISTRACION_RESERVAS, new MarcoIgnorado());

        assertThat(error.get(ESPERA_S, TimeUnit.SECONDS)).isEqualTo(AutorizacionStomp.SIN_PERMISO);
    }

    private Long crearCliente(String email) {
        return jdbc.queryForObject("INSERT INTO usuario (nombre, apellido, email, password, rol)"
                + " VALUES ('Cliente', 'Prueba', ?, 'x', 'CLIENTE') RETURNING id", Long.class, email);
    }

    private String token(Long id, String rol) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(String.valueOf(id))
                .claim("rol", rol)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        return emisor.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private StompSession conectar(String token) throws Exception {
        return conectar(token, new CompletableFuture<>());
    }

    private StompSession conectar(String token, CompletableFuture<String> error) throws Exception {
        StompHeaders cabeceras = new StompHeaders();
        if (token != null) {
            cabeceras.add("Authorization", "Bearer " + token);
        }
        StompSession sesion = stomp.connectAsync("ws://localhost:" + puerto + DestinosTiempoReal.ENDPOINT,
                        new WebSocketHttpHeaders(), cabeceras, new StompSessionHandlerAdapter() {
                            @Override
                            public void handleFrame(StompHeaders headers, Object payload) {
                                error.complete(headers.getFirst("message"));
                            }
                        })
                .get(ESPERA_S, TimeUnit.SECONDS);
        sesiones.add(sesion);
        return sesion;
    }

    private static BlockingQueue<Map<String, Object>> suscribir(StompSession sesion, String destino) {
        BlockingQueue<Map<String, Object>> recibidos = new LinkedBlockingQueue<>();
        sesion.subscribe(destino, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            @SuppressWarnings("unchecked")
            public void handleFrame(StompHeaders headers, Object payload) {
                recibidos.add((Map<String, Object>) payload);
            }
        });
        return recibidos;
    }

    /** Espera a que el servidor registre las suscripciones: el SUBSCRIBE viaja aparte del CONNECTED. */
    private void esperarSuscripciones(int cuantas) throws InterruptedException {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(ESPERA_S);
        while (usuariosConectados.findSubscriptions(s -> true).size() < cuantas && System.nanoTime() < limite) {
            Thread.sleep(50);
        }
        assertThat(usuariosConectados.findSubscriptions(s -> true)).hasSize(cuantas);
        // El registro se actualiza al recibir el SUBSCRIBE; se da un margen para que llegue también al broker.
        Thread.sleep(300);
    }

    private static final class MarcoIgnorado implements StompFrameHandler {
        @Override
        public Type getPayloadType(StompHeaders headers) {
            return byte[].class;
        }

        @Override
        public void handleFrame(StompHeaders headers, Object payload) {
        }
    }
}
