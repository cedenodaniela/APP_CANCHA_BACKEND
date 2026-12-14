package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.reservas.domain.SaldoDeReservas;
import com.canchapp.shared.TransaccionesDirectas;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.PaginaReservas;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaModificadaException;
import com.canchapp.reservas.domain.ReservaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * RF-13 · Los cuatro procesos automáticos, con un repositorio y un notificador en memoria para comprobar
 * lo que importa: qué reservas tocan y que correr dos veces no cambia el resultado (idempotencia).
 */
@DisplayName("Reservas · procesos automáticos (RF-13)")
class ProcesosAutomaticosTest {

    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");
    /** Sábado 28/11/2026 a las 17:00 en Calceta. */
    private static final Instant AHORA = Instant.parse("2026-11-28T22:00:00Z");
    private static final LocalDate HOY = LocalDate.of(2026, 11, 28);

    private ReservasEnMemoria reservas;
    private AvisosEnMemoria avisos;
    private CanchaRepository canchas;
    private final List<Long> devueltas = new ArrayList<>();
    private final Clock reloj = Clock.fixed(AHORA, ZONA);

    @BeforeEach
    void preparar() {
        reservas = new ReservasEnMemoria();
        avisos = new AvisosEnMemoria();
        canchas = mock(CanchaRepository.class);
        when(canchas.findById(1L)).thenReturn(Optional.of(
                Cancha.reconstituir(1L, "Cancha 1", "Sintético", 30, 50, null, true, AHORA, AHORA)));
    }

    /** Reserva por transferencia creada {@code minutosAtras} minutos antes de AHORA, con 15 minutos de plazo. */
    private Reserva pendienteCreadaHace(long id, long minutosAtras) {
        Reserva n = Reserva.nueva(7L, 1L, HOY, 20 * 60, 21 * 60, MetodoPago.TRANSFERENCIA, new BigDecimal("25.00"),
                AHORA.minus(Duration.ofMinutes(minutosAtras)), 15);
        return reservas.agregar(Reserva.reconstituir(id, n.getClienteId(), n.getCanchaId(), n.getFecha(),
                n.getMinutoInicio(), n.getMinutoFin(), n.getMetodoPago(), n.getTotal(), n.getEstado(), n.getCreadaEn(),
                n.getVenceComprobanteEn(), null));
    }

    /** Reserva PAGADA en la fecha y el horario dados. */
    private Reserva pagada(long id, LocalDate fecha, String inicio, String fin) {
        int desde = minutos(inicio);
        int hasta = minutos(fin);
        return reservas.agregar(Reserva.reconstituir(id, 7L, 1L, fecha, desde, hasta, MetodoPago.TRANSFERENCIA,
                new BigDecimal("25.00"), EstadoReserva.PAGADA, AHORA.minus(Duration.ofDays(1)), null, null));
    }

    private static int minutos(String hora) {
        String[] p = hora.split(":");
        return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
    }

    @Nested
    @DisplayName("1 · Expirar")
    class Expirar {

        private ExpirarReservasUseCase expirar() {
            SaldoDeReservas saldo = new SaldoDeReservas() {
                @Override
                public BigDecimal disponible(Long clienteId) {
                    return BigDecimal.ZERO;
                }

                @Override
                public void usar(Long clienteId, Long reservaId, BigDecimal monto, Instant ahora) {
                }

                @Override
                public void devolverUsado(Reserva reserva, Instant ahora) {
                    devueltas.add(reserva.getId());
                }
            };
            return new ExpirarReservasUseCase(reservas, saldo, new TransaccionesDirectas(), avisos, canchas, reloj);
        }

        @Test
        @DisplayName("dada una reserva sin comprobante cuyo plazo venció, cuando corre, entonces expira, libera el horario, devuelve el saldo y avisa (RN-05)")
        void expiraLasVencidas() {
            pendienteCreadaHace(1, 16);
            pendienteCreadaHace(2, 15);
            pendienteCreadaHace(3, 10);

            assertThat(expirar().ejecutar()).isEqualTo(2);

            assertThat(reservas.estado(1)).isEqualTo(EstadoReserva.EXPIRADA);
            assertThat(reservas.estado(2)).isEqualTo(EstadoReserva.EXPIRADA);
            assertThat(reservas.estado(3)).isEqualTo(EstadoReserva.PENDIENTE_COMPROBANTE);
            assertThat(reservas.buscar(1L).orElseThrow().bloqueaHorario()).isFalse();
            assertThat(devueltas).containsExactlyInAnyOrder(1L, 2L);
            assertThat(avisos.de(TipoAviso.RESERVA_EXPIRADA)).containsExactlyInAnyOrder(1L, 2L);
            assertThat(avisos.mensaje(1L, TipoAviso.RESERVA_EXPIRADA))
                    .startsWith("Tu reserva de Cancha 1 hoy de 20:00 a 21:00 expiró");
        }

        @Test
        @DisplayName("dada una ejecución repetida, cuando corre otra vez, entonces no cambia nada ni repite avisos (idempotente)")
        void idempotente() {
            pendienteCreadaHace(1, 20);

            expirar().ejecutar();
            assertThat(expirar().ejecutar()).isZero();

            assertThat(avisos.total()).isEqualTo(1);
            assertThat(devueltas).containsExactly(1L);
        }

        @Test
        @DisplayName("dado que una reserva falla al guardarse, cuando corre, entonces sigue con las demás")
        void unaFallaNoDetieneLasDemas() {
            pendienteCreadaHace(1, 20);
            pendienteCreadaHace(2, 20);
            reservas.fallarAlGuardar(1L);

            assertThat(expirar().ejecutar()).isEqualTo(1);
            assertThat(reservas.estado(2)).isEqualTo(EstadoReserva.EXPIRADA);
        }
    }

    @Nested
    @DisplayName("2 · Avisar antes de expirar")
    class AvisarExpiracion {

        private AvisarExpiracionUseCase avisar() {
            return new AvisarExpiracionUseCase(reservas, avisos, canchas, reloj, 5);
        }

        @Test
        @DisplayName("dadas reservas que vencen en 4, 5 y 6 minutos, cuando corre, entonces avisa solo a las que vencen en 5 o menos")
        void avisaDentroDeLosCincoMinutos() {
            pendienteCreadaHace(1, 11);
            pendienteCreadaHace(2, 10);
            pendienteCreadaHace(3, 9);
            pendienteCreadaHace(4, 20);

            assertThat(avisar().ejecutar()).isEqualTo(2);

            assertThat(avisos.de(TipoAviso.POR_EXPIRAR)).containsExactlyInAnyOrder(1L, 2L);
            assertThat(avisos.mensaje(1L, TipoAviso.POR_EXPIRAR)).startsWith("Te quedan 4 minutos para subir el comprobante");
        }

        @Test
        @DisplayName("dado que ya se avisó, cuando corre cada minuto, entonces no vuelve a avisar (idempotente)")
        void unaSolaVez() {
            pendienteCreadaHace(1, 12);

            avisar().ejecutar();
            assertThat(avisar().ejecutar()).isZero();
            assertThat(avisos.total()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("3 · Recordar el partido")
    class Recordar {

        private RecordarPartidoUseCase recordar() {
            return new RecordarPartidoUseCase(reservas, avisos, canchas, reloj, 2);
        }

        @Test
        @DisplayName("dadas reservas pagadas a las 18:00, 19:00, 20:00 y 16:00, cuando son las 17:00, entonces recuerda solo las que empiezan en 2 horas o menos")
        void recuerdaDentroDeLasDosHoras() {
            pagada(1, HOY, "18:00", "19:00");
            pagada(2, HOY, "19:00", "20:00");
            pagada(3, HOY, "20:00", "21:00");
            pagada(4, HOY, "16:00", "17:00");

            assertThat(recordar().ejecutar()).isEqualTo(2);

            assertThat(avisos.de(TipoAviso.RECORDATORIO_PARTIDO)).containsExactlyInAnyOrder(1L, 2L);
            assertThat(avisos.mensaje(1L, TipoAviso.RECORDATORIO_PARTIDO))
                    .isEqualTo("Tu partido es hoy a las 18:00 en la Cancha 1. ¡Te esperamos!");
        }

        @Test
        @DisplayName("dada una reserva pendiente de comprobante, cuando corre, entonces no recibe recordatorio")
        void soloLasQueSeJuegan() {
            pendienteCreadaHace(1, 1);

            assertThat(recordar().ejecutar()).isZero();
        }

        @Test
        @DisplayName("dado que ya se recordó, cuando corre otra vez, entonces no repite el recordatorio (idempotente)")
        void unaSolaVez() {
            pagada(1, HOY, "18:00", "19:00");

            recordar().ejecutar();
            assertThat(recordar().ejecutar()).isZero();
            assertThat(avisos.total()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("4 · Completar")
    class Completar {

        private CompletarReservasUseCase completar() {
            return new CompletarReservasUseCase(reservas, reloj);
        }

        @Test
        @DisplayName("dadas reservas pagadas que terminaron, que están en curso y de ayer, cuando son las 17:00, entonces completa las terminadas")
        void completaLasTerminadas() {
            pagada(1, HOY, "15:00", "17:00");
            pagada(2, HOY, "16:00", "18:00");
            pagada(3, HOY.minusDays(1), "20:00", "21:00");
            pagada(4, HOY.plusDays(1), "10:00", "11:00");

            assertThat(completar().ejecutar()).isEqualTo(2);

            assertThat(reservas.estado(1)).isEqualTo(EstadoReserva.COMPLETADA);
            assertThat(reservas.estado(2)).isEqualTo(EstadoReserva.PAGADA);
            assertThat(reservas.estado(3)).isEqualTo(EstadoReserva.COMPLETADA);
            assertThat(reservas.estado(4)).isEqualTo(EstadoReserva.PAGADA);
        }

        @Test
        @DisplayName("dada una ejecución repetida, cuando corre otra vez, entonces no cambia nada (idempotente)")
        void idempotente() {
            pagada(1, HOY, "15:00", "16:00");

            completar().ejecutar();
            assertThat(completar().ejecutar()).isZero();
            assertThat(reservas.estado(1)).isEqualTo(EstadoReserva.COMPLETADA);
        }
    }

    @Nested
    @DisplayName("5 · Dejar por cerrar el efectivo vencido (DERCAS 0.8)")
    class PorCerrar {

        private CerrarEfectivoVencidoUseCase cerrar() {
            return new CerrarEfectivoVencidoUseCase(reservas, avisos, canchas, reloj);
        }

        private void confirmadaEnEfectivo(long id, LocalDate fecha, String inicio, String fin) {
            reservas.agregar(Reserva.reconstituir(id, 7L, 1L, fecha, minutos(inicio), minutos(fin), MetodoPago.EFECTIVO,
                    new BigDecimal("25.00"), EstadoReserva.CONFIRMADA, AHORA.minus(Duration.ofDays(1)), null, null));
        }

        @Test
        @DisplayName("dadas reservas en efectivo confirmadas, cuando son las 17:00, entonces deja por cerrar las que terminaron y avisa al administrador")
        void dejaPorCerrarLasTerminadas() {
            confirmadaEnEfectivo(1, HOY, "15:00", "17:00");
            confirmadaEnEfectivo(2, HOY, "16:00", "18:00");
            confirmadaEnEfectivo(3, HOY.minusDays(1), "20:00", "21:00");
            pagada(4, HOY, "14:00", "15:00");

            assertThat(cerrar().ejecutar()).isEqualTo(2);

            assertThat(reservas.estado(1)).isEqualTo(EstadoReserva.POR_CERRAR);
            assertThat(reservas.estado(2)).isEqualTo(EstadoReserva.CONFIRMADA);
            assertThat(reservas.estado(3)).isEqualTo(EstadoReserva.POR_CERRAR);
            assertThat(reservas.estado(4)).isEqualTo(EstadoReserva.PAGADA);
            assertThat(avisos.de(TipoAviso.RESERVA_POR_CERRAR)).containsExactlyInAnyOrder(1L, 3L);
        }

        @Test
        @DisplayName("dada una ejecución repetida, cuando corre otra vez, entonces no cambia nada ni vuelve a avisar (idempotente)")
        void idempotente() {
            confirmadaEnEfectivo(1, HOY, "15:00", "16:00");

            cerrar().ejecutar();
            assertThat(cerrar().ejecutar()).isZero();
            assertThat(avisos.guardados.stream().filter(a -> a.tipo() == TipoAviso.RESERVA_POR_CERRAR)).hasSize(1);
        }
    }

    // ------------------------------------------------------------ Dobles en memoria

    /** Repositorio en memoria: solo lo que usan los procesos automáticos. */
    private static final class ReservasEnMemoria implements ReservaRepository {

        private final Map<Long, Reserva> porId = new LinkedHashMap<>();
        private Long fallar;

        Reserva agregar(Reserva r) {
            porId.put(r.getId(), r);
            return r;
        }

        EstadoReserva estado(long id) {
            return porId.get(id).getEstado();
        }

        void fallarAlGuardar(Long id) {
            fallar = id;
        }

        @Override
        public Reserva guardar(Reserva reserva) {
            if (Objects.equals(reserva.getId(), fallar)) {
                throw new ReservaModificadaException();
            }
            porId.put(reserva.getId(), reserva);
            return reserva;
        }

        @Override
        public Optional<Reserva> buscar(Long id) {
            return Optional.ofNullable(porId.get(id));
        }

        @Override
        public List<Reserva> buscarPendientesQueVencenHasta(Instant limite) {
            return porId.values().stream()
                    .filter(r -> r.getEstado() == EstadoReserva.PENDIENTE_COMPROBANTE)
                    .filter(r -> !r.getVenceComprobanteEn().isAfter(limite))
                    .toList();
        }

        @Override
        public List<Reserva> buscarPorEstadosEntre(Set<EstadoReserva> estados, LocalDate desde, LocalDate hasta) {
            return porId.values().stream()
                    .filter(r -> estados.contains(r.getEstado()))
                    .filter(r -> !r.getFecha().isBefore(desde) && !r.getFecha().isAfter(hasta))
                    .toList();
        }

        @Override
        public List<Reserva> buscarPorEstadoHasta(EstadoReserva estado, LocalDate hasta) {
            return porId.values().stream()
                    .filter(r -> r.getEstado() == estado && !r.getFecha().isAfter(hasta))
                    .toList();
        }

        @Override
        public List<Reserva> buscarPendientesDeComprobante(Long clienteId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Reserva> buscarEnVerificacion() {
            throw new UnsupportedOperationException();
        }

        @Override
        public int contarEfectivoPorPagar(Long clienteId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int contarInasistencias(Long clienteId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Reserva> buscarDeCliente(Long clienteId, Set<EstadoReserva> estados) {
            throw new UnsupportedOperationException();
        }

        @Override
        public PaginaReservas buscarPaginaDeCliente(Long clienteId, Set<EstadoReserva> estados, int pagina, int tamano) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Set<Integer> minutosOcupados(Long canchaId, LocalDate fecha) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int contarActivasEnHorario(Long canchaId, LocalDate fecha, int minutoInicio, int minutoFin) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int contarActivasDeCancha(Long canchaId, LocalDate desde) {
            throw new UnsupportedOperationException();
        }
    }

    /** Notificador en memoria que respeta «una vez por reserva y tipo», como el índice único de V9. */
    private static final class AvisosEnMemoria implements Notificador {

        private final List<Aviso> guardados = new ArrayList<>();

        @Override
        public void notificar(Aviso aviso) {
            guardados.add(aviso);
        }

        @Override
        public boolean notificarUnaVez(Aviso aviso) {
            boolean existe = guardados.stream()
                    .anyMatch(a -> Objects.equals(a.reservaId(), aviso.reservaId()) && a.tipo() == aviso.tipo());
            if (existe) {
                return false;
            }
            guardados.add(aviso);
            return true;
        }

        /** Las tareas de cada minuto no avisan al administrador; si lo hicieran, se guarda con el usuario 0. */
        @Override
        public void notificarAdministradores(Long reservaId, TipoAviso tipo, String titulo, String mensaje,
                                             java.time.Instant creadoEn) {
            guardados.add(new Aviso(0L, reservaId, tipo, titulo, mensaje, creadoEn));
        }

        Set<Long> de(TipoAviso tipo) {
            return guardados.stream().filter(a -> a.tipo() == tipo).map(Aviso::reservaId).collect(Collectors.toSet());
        }

        String mensaje(Long reservaId, TipoAviso tipo) {
            return guardados.stream()
                    .filter(a -> Objects.equals(a.reservaId(), reservaId) && a.tipo() == tipo)
                    .map(Aviso::mensaje).findFirst().orElseThrow();
        }

        int total() {
            return guardados.size();
        }
    }
}
