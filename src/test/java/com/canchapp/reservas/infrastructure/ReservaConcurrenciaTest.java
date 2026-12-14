package com.canchapp.reservas.infrastructure;

import com.canchapp.notificaciones.domain.DispositivoRepository;
import com.canchapp.notificaciones.domain.AvisoNoEncontradoException;
import com.canchapp.notificaciones.application.RegistrarDispositivoUseCase;
import com.canchapp.notificaciones.application.ConsultarAvisosUseCase;
import com.canchapp.canchas.domain.ReservasActivasDeCancha;
import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.pagos.application.CancelarReservaUseCase;
import com.canchapp.pagos.application.CobrarEfectivoUseCase;
import com.canchapp.pagos.domain.SaldoRepository;
import com.canchapp.pagos.domain.TipoMovimientoSaldo;
import com.canchapp.reportes.application.GenerarReporteUseCase;
import com.canchapp.reservas.domain.SaldoInsuficienteException;
import com.canchapp.pagos.application.VerificarComprobanteUseCase;
import com.canchapp.reservas.application.ConsultarReservasUseCase;
import com.canchapp.reservas.application.ExpirarReservasUseCase;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.application.ReservarCanchaUseCase;
import com.canchapp.reservas.domain.HorarioOcupadoException;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaModificadaException;
import com.canchapp.reservas.domain.ReservaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Duration;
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
        "canchapp.admin-inicial.contrasena=",
        // Los procesos de cada minuto (RF-13) se llaman a mano en las pruebas.
        "canchapp.tareas.activas=false"
})
@DisplayName("Reservas · contra PostgreSQL (RN-04, RN-06, RNF-01, RF-13)")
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
    private ExpirarReservasUseCase expirar;
    @Autowired
    private ConsultarReservasUseCase consultarReservas;
    @Autowired
    private CobrarEfectivoUseCase cobrarEfectivo;
    @Autowired
    private CancelarReservaUseCase cancelarReserva;
    @Autowired
    private SaldoRepository saldos;
    @Autowired
    private GenerarReporteUseCase reportes;
    @Autowired
    private Notificador notificador;
    @Autowired
    private ConsultarAvisosUseCase consultarAvisos;
    @Autowired
    private RegistrarDispositivoUseCase registrarDispositivo;
    @Autowired
    private DispositivoRepository dispositivos;
    @Autowired
    private com.canchapp.pagos.application.ConsultarHistorialComprobantesUseCase historialComprobantes;
    @Autowired
    private JdbcTemplate jdbc;

    private final List<Long> clientes = new ArrayList<>();
    private LocalDate manana;

    @BeforeEach
    void preparar() {
        jdbc.update("DELETE FROM aviso");
        jdbc.update("DELETE FROM dispositivo");
        jdbc.update("DELETE FROM movimiento_saldo");
        jdbc.update("DELETE FROM saldo_cliente");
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
                    reservar.reservar(cliente, CANCHA, manana, List.of("20:00", "21:00"));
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
        Reserva primera = reservar.reservar(clientes.get(0), CANCHA, manana, List.of("21:00", "22:00")).reserva();
        assertThatThrownBy(() -> reservar.reservar(clientes.get(1), CANCHA, manana, List.of("22:00", "23:00")))
                .isInstanceOf(HorarioOcupadoException.class);

        reservas.guardar(primera.expirar(primera.getVenceComprobanteEn()));
        Reserva segunda = reservar.reservar(clientes.get(1), CANCHA, manana, List.of("22:00", "23:00")).reserva();

        assertThat(segunda.getId()).isNotNull();
        assertThat(reservas.minutosOcupados(CANCHA, manana)).containsExactlyInAnyOrder(22 * 60, 23 * 60);
    }

    @Test
    @DisplayName("dado un comprobante rechazado, cuando otro cliente pide ese horario, entonces puede reservarlo y el primero tiene su aviso (RN-06)")
    void rechazoLiberaElHorario() {
        Reserva primera = reservar.reservar(clientes.get(0), CANCHA, manana, List.of("19:00")).reserva();
        Reserva enVerificacion = reservas.guardar(primera.subirComprobante(Instant.now()));

        verificar.rechazar(enVerificacion.getId(), "El monto no coincide");
        Reserva segunda = reservar.reservar(clientes.get(1), CANCHA, manana, List.of("19:00")).reserva();

        assertThat(segunda.getId()).isNotNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM aviso WHERE usuario_id = ? AND tipo = 'COMPROBANTE_RECHAZADO'",
                Integer.class, clientes.get(0))).isEqualTo(1);
    }

    @Test
    @DisplayName("dados dos administradores con la misma reserva abierta, cuando los dos la revisan, entonces solo vale el primero")
    void dosAdministradores() {
        Reserva creada = reservar.reservar(clientes.get(0), CANCHA, manana, List.of("22:00")).reserva();
        Reserva enVerificacion = reservas.guardar(creada.subirComprobante(Instant.now()));
        // Los dos leyeron la misma versión de la reserva.
        Reserva vistaDelPrimero = reservas.buscar(enVerificacion.getId()).orElseThrow();
        Reserva vistaDelSegundo = reservas.buscar(enVerificacion.getId()).orElseThrow();

        reservas.guardar(vistaDelPrimero.aprobarComprobante());

        assertThatThrownBy(() -> reservas.guardar(vistaDelSegundo.rechazarComprobante("No llegó la transferencia")))
                .isInstanceOf(ReservaModificadaException.class);
        Reserva guardada = reservas.buscar(enVerificacion.getId()).orElseThrow();
        assertThat(guardada.getEstado()).isEqualTo(EstadoReserva.PAGADA);
        assertThat(reservas.minutosOcupados(CANCHA, manana)).contains(22 * 60);
    }

    @Test
    @DisplayName("dada una reserva cuyo plazo venció, cuando corre el proceso dos veces, entonces expira una vez, libera el horario y avisa una sola vez (RF-13)")
    void procesoDeExpiracion() {
        // Creada hace 20 minutos con 15 de plazo: ya venció.
        Reserva vencida = reservas.guardar(Reserva.nueva(clientes.get(0), CANCHA, manana, 17 * 60, 18 * 60,
                MetodoPago.TRANSFERENCIA, new BigDecimal("20.00"), Instant.now().minus(Duration.ofMinutes(20)), 15));
        assertThat(reservas.minutosOcupados(CANCHA, manana)).contains(17 * 60);

        assertThat(expirar.ejecutar()).isEqualTo(1);
        assertThat(expirar.ejecutar()).isZero();

        assertThat(reservas.buscar(vencida.getId()).orElseThrow().getEstado()).isEqualTo(EstadoReserva.EXPIRADA);
        assertThat(reservas.minutosOcupados(CANCHA, manana)).doesNotContain(17 * 60);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM aviso WHERE reserva_id = ? AND tipo = 'RESERVA_EXPIRADA'",
                Integer.class, vencida.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("dado un aviso de una sola vez, cuando se intenta guardar de nuevo, entonces el índice de V9 lo impide (RF-13)")
    void avisoUnaSolaVez() {
        Reserva r = reservar.reservar(clientes.get(0), CANCHA, manana, List.of("12:00")).reserva();
        Aviso aviso = new Aviso(clientes.get(0), r.getId(), TipoAviso.POR_EXPIRAR, "Sube tu comprobante", "Te quedan 5 minutos.",
                Instant.now());

        assertThat(notificador.notificarUnaVez(aviso)).isTrue();
        assertThat(notificador.notificarUnaVez(aviso)).isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM aviso WHERE reserva_id = ?", Integer.class, r.getId()))
                .isEqualTo(1);
        // El índice también lo impide si alguien se salta la verificación previa.
        assertThatThrownBy(() -> jdbc.update("INSERT INTO aviso (usuario_id, reserva_id, tipo, titulo, mensaje, fecha_creacion)"
                + " VALUES (?, ?, 'POR_EXPIRAR', 't', 'm', NOW())", clientes.get(0), r.getId()))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("dadas reservas vigentes y cerradas de dos clientes, cuando uno pide las suyas, entonces solo ve las propias, separadas y con el historial por páginas (RF-14)")
    void misReservas() {
        Long ana = clientes.get(0);
        Long luis = clientes.get(1);
        Reserva tarde = reservar.reservar(ana, CANCHA, manana, List.of("21:00")).reserva();
        Reserva temprano = reservar.reservar(ana, CANCHA, manana, List.of("10:00")).reserva();
        reservar.reservar(luis, CANCHA, manana, List.of("15:00"));
        // 21 reservas cerradas de Ana: una página completa de 20 y una más.
        for (int i = 0; i < 21; i++) {
            Reserva vieja = Reserva.nueva(ana, CANCHA, manana, 12 * 60, 13 * 60, MetodoPago.TRANSFERENCIA,
                    new BigDecimal("20.00"), Instant.now().minus(Duration.ofHours(1)), 15);
            reservas.guardar(vieja.expirar(Instant.now()));
        }

        assertThat(consultarReservas.proximas(ana)).extracting(d -> d.reserva().getId())
                .containsExactly(temprano.getId(), tarde.getId());
        ConsultarReservasUseCase.PaginaDetalles primera = consultarReservas.historial(ana, 0);
        ConsultarReservasUseCase.PaginaDetalles segunda = consultarReservas.historial(ana, 1);
        assertThat(primera.reservas()).hasSize(20);
        assertThat(primera.hayMas()).isTrue();
        assertThat(segunda.reservas()).hasSize(1);
        assertThat(segunda.hayMas()).isFalse();
        assertThat(consultarReservas.proximas(luis)).hasSize(1);
        assertThat(consultarReservas.historial(luis, 0).reservas()).isEmpty();
    }

    @Test
    @DisplayName("dada una reserva en efectivo por pagar o por cerrar, cuando reserva otra en efectivo, entonces no puede; tras una inasistencia queda limitado a transferencia (RN-07, RN-08)")
    void efectivo() {
        Long ana = clientes.get(0);
        Reserva primera = reservar.reservar(ana, CANCHA, manana, List.of("16:00"), MetodoPago.EFECTIVO).reserva();
        assertThat(primera.getEstado()).isEqualTo(EstadoReserva.CONFIRMADA);

        assertThatThrownBy(() -> reservar.reservar(ana, CANCHA, manana, List.of("17:00"), MetodoPago.EFECTIVO))
                .hasFieldOrPropertyWithValue("codigo", "EFECTIVO_NO_DISPONIBLE");

        // Termina el horario sin cerrarla: queda POR_CERRAR y sigue contando para RN-07 (DERCAS 0.8).
        Reserva porCerrar = reservas.guardar(primera.porCerrar(primera.fin()));
        assertThat(porCerrar.getEstado()).isEqualTo(EstadoReserva.POR_CERRAR);
        assertThatThrownBy(() -> reservar.reservar(ana, CANCHA, manana, List.of("17:00"), MetodoPago.EFECTIVO))
                .hasFieldOrPropertyWithValue("codigo", "EFECTIVO_NO_DISPONIBLE");

        // «No asistió» antes de la hora de inicio no se permite; la prueba lo marca ya pasado el partido.
        assertThatThrownBy(() -> cobrarEfectivo.marcarInasistencia(primera.getId()))
                .hasFieldOrPropertyWithValue("codigo", "PARTIDO_NO_INICIA");
        reservas.guardar(porCerrar.marcarInasistencia(primera.fin()));
        // Ya no tiene una por pagar, pero la inasistencia la limita (la política inicial de V3 limita).
        assertThatThrownBy(() -> reservar.reservar(ana, CANCHA, manana, List.of("17:00"), MetodoPago.EFECTIVO))
                .hasMessage("Por una inasistencia anterior, solo puedes reservar pagando por transferencia.");
        assertThat(reservar.reservar(ana, CANCHA, manana, List.of("17:00"), MetodoPago.TRANSFERENCIA)
                .reserva().getEstado()).isEqualTo(EstadoReserva.PENDIENTE_COMPROBANTE);
    }

    @Test
    @DisplayName("dada una reserva pagada, cuando el cliente la cancela, entonces el horario se libera y el total queda como saldo; una segunda cancelación no acredita otra vez (RF-12)")
    void cancelarPagada() {
        Long ana = clientes.get(0);
        Reserva r = reservar.reservar(ana, CANCHA, manana, List.of("18:00"), MetodoPago.EFECTIVO).reserva();
        Reserva pagada = cobrarEfectivo.registrarPago(r.getId());

        CancelarReservaUseCase.Cancelacion c = cancelarReserva.ejecutar(pagada.getId(), ana);

        assertThat(c.reserva().getEstado()).isEqualTo(EstadoReserva.CANCELADA);
        assertThat(c.saldoAcreditado()).isEqualByComparingTo(pagada.getTotal());
        assertThat(saldos.saldoDe(ana)).isEqualByComparingTo(pagada.getTotal());
        assertThat(saldos.ultimosMovimientos(ana, 10)).singleElement()
                .satisfies(m -> assertThat(m.reservaId()).isEqualTo(pagada.getId()));
        assertThat(reservas.minutosOcupados(CANCHA, manana)).doesNotContain(18 * 60);
        assertThatThrownBy(() -> cancelarReserva.ejecutar(pagada.getId(), ana))
                .hasFieldOrPropertyWithValue("codigo", "TRANSICION_INVALIDA");
        assertThat(saldos.saldoDe(ana)).isEqualByComparingTo(pagada.getTotal());
        // RN-10: la base de datos nunca deja el saldo negativo.
        assertThatThrownBy(() -> jdbc.update("UPDATE saldo_cliente SET saldo = saldo - 1000 WHERE cliente_id = ?", ana))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("dado un saldo de $25, cuando el cliente reserva $20 usándolo, entonces queda PAGADA y le quedan $5 (RF-11)")
    void usarSaldoQueCubreTodo() {
        Long ana = clientes.get(0);
        saldos.acreditar(ana, null, TipoMovimientoSaldo.CANCELACION, new BigDecimal("25.00"), Instant.now());

        Reserva r = reservar.reservar(ana, CANCHA, manana, List.of("10:00"), MetodoPago.TRANSFERENCIA, true).reserva();

        assertThat(r.getEstado()).isEqualTo(EstadoReserva.PAGADA);
        assertThat(r.getMetodoPago()).isEqualTo(MetodoPago.SALDO_FAVOR);
        assertThat(saldos.saldoDe(ana)).isEqualByComparingTo("5.00");
        assertThat(saldos.ultimosMovimientos(ana, 10)).extracting(m -> m.tipo())
                .containsExactly(TipoMovimientoSaldo.USO, TipoMovimientoSaldo.CANCELACION);
    }

    @Test
    @DisplayName("dada una reserva vencida que usó $10 de saldo, cuando expira, entonces el saldo vuelve al cliente (RF-11, RF-13)")
    void expirarDevuelveSaldo() {
        Long ana = clientes.get(0);
        saldos.acreditar(ana, null, TipoMovimientoSaldo.CANCELACION, new BigDecimal("10.00"), Instant.now());
        Reserva vencida = reservas.guardar(Reserva.nueva(ana, CANCHA, manana, 13 * 60, 14 * 60, MetodoPago.TRANSFERENCIA,
                new BigDecimal("20.00"), Instant.now().minus(Duration.ofMinutes(20)), 15, new BigDecimal("10.00")));
        assertThat(saldos.debitar(ana, vencida.getId(), new BigDecimal("10.00"), Instant.now())).isTrue();
        assertThat(saldos.saldoDe(ana)).isZero();

        expirar.ejecutar();

        assertThat(saldos.saldoDe(ana)).isEqualByComparingTo("10.00");
        assertThat(saldos.ultimosMovimientos(ana, 1)).singleElement()
                .satisfies(m -> assertThat(m.tipo()).isEqualTo(TipoMovimientoSaldo.DEVOLUCION));
    }

    @Test
    @DisplayName("dadas dos reservas simultáneas que quieren usar el mismo saldo, cuando llegan a la vez, entonces solo una lo usa y el saldo nunca queda negativo (RN-10)")
    void mismoSaldoAlaVez() throws Exception {
        Long ana = clientes.get(0);
        saldos.acreditar(ana, null, TipoMovimientoSaldo.CANCELACION, new BigDecimal("25.00"), Instant.now());
        ExecutorService hilos = Executors.newFixedThreadPool(2);
        CountDownLatch salida = new CountDownLatch(1);
        List<Future<Boolean>> resultados = new ArrayList<>();
        for (List<String> bloques : List.of(List.of("10:00"), List.of("11:00"))) {
            resultados.add(hilos.submit(() -> {
                salida.await();
                try {
                    reservar.reservar(ana, CANCHA, manana, bloques, MetodoPago.TRANSFERENCIA, true);
                    return true;
                } catch (SaldoInsuficienteException e) {
                    return false;
                }
            }));
        }
        salida.countDown();
        int creadas = 0;
        for (Future<Boolean> r : resultados) {
            if (r.get()) {
                creadas++;
            }
        }
        hilos.shutdown();

        // Si las dos leyeron $25 a la vez, la segunda no pudo descontar y su reserva se deshizo; si no,
        // la segunda usó lo que quedaba. En los dos casos no se gastó más de lo que había.
        BigDecimal usado = jdbc.queryForObject("SELECT COALESCE(SUM(saldo_aplicado), 0) FROM reserva WHERE cliente_id = ?",
                BigDecimal.class, ana);
        assertThat(saldos.saldoDe(ana).signum()).isGreaterThanOrEqualTo(0);
        assertThat(usado.add(saldos.saldoDe(ana))).isEqualByComparingTo("25.00");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM reserva WHERE cliente_id = ?", Integer.class, ana))
                .isEqualTo(creadas);
    }

    @Test
    @DisplayName("dada una reserva en efectivo pagada y otra cancelada con saldo, cuando se pide el reporte de mañana, entonces los números salen de la base de datos (RF-17)")
    void reporteContraLaBase() {
        Long ana = clientes.get(0);
        Reserva cobrada = reservar.reservar(ana, CANCHA, manana, List.of("10:00"), MetodoPago.EFECTIVO).reserva();
        cobrarEfectivo.registrarPago(cobrada.getId());
        Reserva otra = reservar.reservar(clientes.get(1), CANCHA, manana, List.of("12:00"), MetodoPago.EFECTIVO).reserva();
        cobrarEfectivo.registrarPago(otra.getId());
        cancelarReserva.ejecutar(otra.getId(), clientes.get(1));

        GenerarReporteUseCase.Reporte r = reportes.ejecutar(manana, manana);

        assertThat(r.ingresos().efectivo()).isEqualByComparingTo(cobrada.getTotal());
        assertThat(r.reservas().pagadas()).isEqualTo(1);
        assertThat(r.reservas().canceladas()).isEqualTo(1);
        assertThat(r.reservas().saldoPorCancelaciones()).isEqualByComparingTo(otra.getTotal());
        assertThat(r.ocupacion().horasReservadas()).isEqualByComparingTo("1.0");
    }

    @Test
    @DisplayName("dados avisos de dos clientes, cuando uno los lista y los marca, entonces solo ve y marca los suyos; y un celular pasa al último que inicia sesión en él (RF-16)")
    void avisosYDispositivos() {
        Long ana = clientes.get(0);
        Long beto = clientes.get(1);
        Instant ahora = Instant.now();
        notificador.notificar(new Aviso(ana, null, TipoAviso.SALDO_AGREGADO, "Uno", "Primero", ahora.minusSeconds(60)));
        notificador.notificar(new Aviso(ana, null, TipoAviso.PAGO_APROBADO, "Dos", "Segundo", ahora));
        notificador.notificar(new Aviso(beto, null, TipoAviso.PAGO_APROBADO, "Otro", "De Beto", ahora));

        ConsultarAvisosUseCase.PaginaAvisos primera = consultarAvisos.listar(ana, 0, 1);
        assertThat(primera.total()).isEqualTo(2);
        assertThat(primera.noLeidos()).isEqualTo(2);
        assertThat(primera.avisos()).singleElement().satisfies(a -> assertThat(a.aviso().titulo()).isEqualTo("Dos"));

        Long deBeto = consultarAvisos.listar(beto, 0, 10).avisos().get(0).id();
        assertThatThrownBy(() -> consultarAvisos.marcarLeido(deBeto, ana)).isInstanceOf(AvisoNoEncontradoException.class);
        consultarAvisos.marcarLeido(primera.avisos().get(0).id(), ana);
        assertThat(consultarAvisos.noLeidos(ana)).isEqualTo(1);
        consultarAvisos.marcarTodosLeidos(ana);
        assertThat(consultarAvisos.noLeidos(ana)).isZero();
        assertThat(consultarAvisos.noLeidos(beto)).isEqualTo(1);

        registrarDispositivo.registrar(ana, "token-del-celular");
        registrarDispositivo.registrar(beto, "token-del-celular");
        assertThat(dispositivos.tokensDe(ana)).isEmpty();
        assertThat(dispositivos.tokensDe(beto)).containsExactly("token-del-celular");
        registrarDispositivo.eliminar(ana, "token-del-celular");
        assertThat(dispositivos.tokensDe(beto)).containsExactly("token-del-celular");
        registrarDispositivo.eliminar(beto, "token-del-celular");
        assertThat(dispositivos.tokensDe(beto)).isEmpty();
    }

    @Test
    @DisplayName("dada la base de datos, cuando se intenta guardar una media hora en una reserva, una tarifa, un bloqueo o el horario, entonces lo rechaza: los bloques son de 1 hora (RN-01, V13)")
    void laBaseSoloAceptaHorasEnteras() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO tarifa (dias_semana, inicio_minutos, fin_minutos, precio_hora) "
                + "VALUES (127, 630, 720, 20.00)")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO bloqueo (cancha_id, fecha, inicio_minutos, fin_minutos, motivo) "
                + "VALUES (1, ?, 600, 630, 'Prueba')", manana)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE horario_atencion SET apertura_minutos = 630 WHERE dia_semana = 1"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO reserva (cliente_id, cancha_id, fecha, inicio_minutos, fin_minutos, "
                + "metodo_pago, total, estado, fecha_creacion) VALUES (?, 1, ?, 630, 750, 'EFECTIVO', 20.00, 'CONFIRMADA', NOW())",
                clientes.get(0), manana)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("dados un comprobante aprobado, uno rechazado y uno por revisar, cuando se pide el historial, entonces cada filtro trae los suyos con quién los revisó (RF-09, V14)")
    void historialDeComprobantes() {
        Long admin = jdbc.queryForObject("INSERT INTO usuario (nombre, apellido, email, password, rol)"
                + " VALUES ('Daniela', 'Admin', 'concurrencia-admin@canchapp.test', 'x', 'ADMINISTRADOR') RETURNING id", Long.class);
        Long[] ids = new Long[3];
        String[] horas = {"10:00", "12:00", "14:00"};
        for (int i = 0; i < 3; i++) {
            Reserva r = reservar.reservar(clientes.get(i), CANCHA, manana, List.of(horas[i])).reserva();
            jdbc.update("INSERT INTO comprobante (reserva_id, clave_imagen, fecha_subida) VALUES (?, ?, NOW() + ? * INTERVAL '1 minute')",
                    r.getId(), "c" + i + ".webp", i);
            reservas.guardar(reservas.buscar(r.getId()).orElseThrow().subirComprobante(Instant.now()));
            ids[i] = r.getId();
        }

        verificar.aprobar(ids[0], admin);
        verificar.rechazar(ids[1], "El monto no coincide", admin);

        var todos = historialComprobantes.ejecutar(null, 0, 20);
        assertThat(todos.total()).isEqualTo(3);
        assertThat(todos.comprobantes()).extracting(c -> c.reservaId()).containsExactly(ids[2], ids[1], ids[0]);
        var aprobados = historialComprobantes.ejecutar(com.canchapp.pagos.domain.RevisionesComprobante.Filtro.APROBADOS, 0, 20);
        assertThat(aprobados.comprobantes()).singleElement().satisfies(c -> {
            assertThat(c.reservaId()).isEqualTo(ids[0]);
            assertThat(c.revisadoPor()).isEqualTo("Daniela Admin");
            assertThat(c.revisadoEn()).isNotNull();
        });
        var rechazados = historialComprobantes.ejecutar(com.canchapp.pagos.domain.RevisionesComprobante.Filtro.RECHAZADOS, 0, 20);
        assertThat(rechazados.comprobantes()).singleElement()
                .satisfies(c -> assertThat(c.motivoRechazo()).isEqualTo("El monto no coincide"));
        var porRevisar = historialComprobantes.ejecutar(com.canchapp.pagos.domain.RevisionesComprobante.Filtro.POR_REVISAR, 0, 20);
        assertThat(porRevisar.comprobantes()).singleElement().satisfies(c -> {
            assertThat(c.reservaId()).isEqualTo(ids[2]);
            assertThat(c.resultado()).isNull();
        });
    }
}
