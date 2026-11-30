package com.canchapp.reservas.infrastructure;

import com.canchapp.canchas.domain.ReservasActivasDeCancha;
import com.canchapp.pagos.application.VerificarComprobanteUseCase;
import com.canchapp.reservas.application.ReservarCanchaUseCase;
import com.canchapp.reservas.domain.HorarioOcupadoException;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaModificadaException;
import com.canchapp.reservas.domain.ReservaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RN-04 contra PostgreSQL de verdad (RNF-01): el índice único parcial de V6 es el que impide la
 * doble reserva cuando varias solicitudes pasan a la vez la validación del caso de uso.
 * <p>
 * Levanta PostgreSQL con Testcontainers; si la máquina no tiene Docker, la prueba se omite. En
 * GitHub Actions siempre corre.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "canchapp.seguridad.jwt-secreto=clave-de-prueba-de-al-menos-32-caracteres!!",
        "spring.datasource.username=canchapp",
        "spring.datasource.password=canchapp",
        "canchapp.admin-inicial.email=",
        "canchapp.admin-inicial.contrasena="
})
@DisplayName("Reservas · concurrencia contra PostgreSQL (RN-04, RN-06, RNF-01)")
class ReservaConcurrenciaTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> BASE = new PostgreSQLContainer<>("postgres:15-alpine");

    private static final int SOLICITUDES = 10;
    /** Cancha 1, sembrada por V4. */
    private static final Long CANCHA = 1L;

    @Autowired
    private ReservarCanchaUseCase reservar;
    @Autowired
    private ReservaRepository reservas;
    @Autowired
    private ReservasActivasDeCancha activasDeCancha;
    @Autowired
    private VerificarComprobanteUseCase verificar;
    @Autowired
    private JdbcTemplate jdbc;

    private final List<Long> clientes = new ArrayList<>();
    private LocalDate manana;

    @BeforeEach
    void preparar() {
        jdbc.update("DELETE FROM aviso");
        jdbc.update("DELETE FROM reserva");
        jdbc.update("DELETE FROM usuario WHERE email LIKE 'concurrencia%'");
        clientes.clear();
        for (int i = 0; i < SOLICITUDES; i++) {
            clientes.add(jdbc.queryForObject("INSERT INTO usuario (nombre, apellido, email, password, rol)"
                    + " VALUES ('Cliente', 'Prueba', ?, 'x', 'CLIENTE') RETURNING id", Long.class,
                    "concurrencia" + i + "@canchapp.test"));
        }
        // Mañana: el bloque de las 20:00 nunca está en el pasado, sin importar la hora de la prueba.
        manana = LocalDate.now(ZoneId.of("America/Guayaquil")).plusDays(1);
    }

    @Test
    @DisplayName("dadas 10 solicitudes simultáneas sobre el mismo bloque, cuando llegan a la vez, entonces se crea una sola reserva")
    void diezSolicitudesUnaReserva() throws Exception {
        ExecutorService hilos = Executors.newFixedThreadPool(SOLICITUDES);
        CountDownLatch salida = new CountDownLatch(1);
        List<Future<Boolean>> resultados = new ArrayList<>();
        for (Long cliente : clientes) {
            Callable<Boolean> intento = () -> {
                salida.await();
                try {
                    reservar.reservar(cliente, CANCHA, manana, List.of("20:00", "20:30"));
                    return true;
                } catch (HorarioOcupadoException e) {
                    return false;
                }
            };
            resultados.add(hilos.submit(intento));
        }
        salida.countDown();

        int creadas = 0;
        for (Future<Boolean> resultado : resultados) {
            if (resultado.get()) {
                creadas++;
            }
        }
        hilos.shutdown();

        assertThat(creadas).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM reserva", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM bloque_reservado WHERE activo", Integer.class)).isEqualTo(2);
        assertThat(activasDeCancha.contar(CANCHA)).isEqualTo(1);
    }

    @Test
    @DisplayName("dada una reserva que expiró, cuando otro cliente pide esos bloques, entonces puede reservarlos")
    void reservaExpiradaLiberaElHorario() {
        Reserva primera = reservar.reservar(clientes.get(0), CANCHA, manana, List.of("21:00", "21:30")).reserva();
        assertThatThrownBy(() -> reservar.reservar(clientes.get(1), CANCHA, manana, List.of("21:30", "22:00")))
                .isInstanceOf(HorarioOcupadoException.class);

        reservas.guardar(primera.expirar(primera.getVenceComprobanteEn()));
        Reserva segunda = reservar.reservar(clientes.get(1), CANCHA, manana, List.of("21:30", "22:00")).reserva();

        assertThat(segunda.getId()).isNotNull();
        assertThat(reservas.minutosOcupados(CANCHA, manana)).containsExactlyInAnyOrder(21 * 60 + 30, 22 * 60);
    }

    @Test
    @DisplayName("dado un comprobante rechazado, cuando otro cliente pide ese horario, entonces puede reservarlo y el primero tiene su aviso (RN-06)")
    void rechazoLiberaElHorario() {
        Reserva primera = reservar.reservar(clientes.get(0), CANCHA, manana, List.of("19:00", "19:30")).reserva();
        Reserva enVerificacion = reservas.guardar(primera.subirComprobante(Instant.now()));

        verificar.rechazar(enVerificacion.getId(), "El monto no coincide");
        Reserva segunda = reservar.reservar(clientes.get(1), CANCHA, manana, List.of("19:00", "19:30")).reserva();

        assertThat(segunda.getId()).isNotNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM aviso WHERE usuario_id = ? AND tipo = 'COMPROBANTE_RECHAZADO'",
                Integer.class, clientes.get(0))).isEqualTo(1);
    }

    @Test
    @DisplayName("dados dos administradores con la misma reserva abierta, cuando los dos la revisan, entonces solo vale el primero")
    void dosAdministradores() {
        Reserva creada = reservar.reservar(clientes.get(0), CANCHA, manana, List.of("22:00", "22:30")).reserva();
        Reserva enVerificacion = reservas.guardar(creada.subirComprobante(Instant.now()));
        // Los dos leyeron la misma versión de la reserva.
        Reserva vistaDelPrimero = reservas.buscar(enVerificacion.getId()).orElseThrow();
        Reserva vistaDelSegundo = reservas.buscar(enVerificacion.getId()).orElseThrow();

        reservas.guardar(vistaDelPrimero.aprobarComprobante());

        assertThatThrownBy(() -> reservas.guardar(vistaDelSegundo.rechazarComprobante("No llegó la transferencia")))
                .isInstanceOf(ReservaModificadaException.class);
        Reserva guardada = reservas.buscar(enVerificacion.getId()).orElseThrow();
        assertThat(guardada.getEstado()).isEqualTo(EstadoReserva.PAGADA);
        assertThat(reservas.minutosOcupados(CANCHA, manana)).contains(22 * 60, 22 * 60 + 30);
    }
}
