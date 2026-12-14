package com.canchapp.reservas.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Entidad Reserva: las nueve transiciones del diagrama de estados (AGENTS.md §5) se prueban antes
 * de exponerlas en un endpoint (PLANIFICACION §6).
 */
@DisplayName("Reserva · estados y transiciones (RF-07)")
class ReservaTest {

    /** Sábado 28 de noviembre de 2026, 10:00 en Guayaquil (UTC-5). */
    private static final Instant AHORA = Instant.parse("2026-11-28T15:00:00Z");
    private static final LocalDate MANANA = LocalDate.of(2026, 11, 29);
    private static final int MINUTOS_EXPIRACION = 15;
    private static final int HORAS_CANCELACION = 3;

    /** Mañana de 18:00 a 20:00 (2 bloques de 1 hora a $25). */
    private static Reserva nueva(MetodoPago metodo) {
        return Reserva.nueva(7L, 1L, MANANA, 18 * 60, 20 * 60, metodo, new BigDecimal("50.00"), AHORA, MINUTOS_EXPIRACION);
    }

    @Nested
    @DisplayName("Al crearla")
    class AlCrear {

        @Test
        @DisplayName("dada una transferencia, cuando se reserva, entonces queda PENDIENTE_COMPROBANTE con 15 minutos para el comprobante (RN-05)")
        void transferencia() {
            Reserva r = nueva(MetodoPago.TRANSFERENCIA);

            assertThat(r.getEstado()).isEqualTo(EstadoReserva.PENDIENTE_COMPROBANTE);
            assertThat(r.getVenceComprobanteEn()).isEqualTo(AHORA.plus(Duration.ofMinutes(15)));
            assertThat(r.getTotal()).isEqualByComparingTo("50.00");
            assertThat(r.getTotal().scale()).isEqualTo(2);
            assertThat(r.bloqueaHorario()).isTrue();
        }

        @Test
        @DisplayName("dado efectivo, cuando se reserva, entonces queda CONFIRMADA sin plazo de comprobante")
        void efectivo() {
            Reserva r = nueva(MetodoPago.EFECTIVO);

            assertThat(r.getEstado()).isEqualTo(EstadoReserva.CONFIRMADA);
            assertThat(r.getVenceComprobanteEn()).isNull();
        }

        @Test
        @DisplayName("dado saldo a favor que cubre el total, cuando se reserva, entonces queda PAGADA directamente")
        void saldoFavor() {
            assertThat(nueva(MetodoPago.SALDO_FAVOR).getEstado()).isEqualTo(EstadoReserva.PAGADA);
        }

        @Test
        @DisplayName("dada una reserva sin ninguna hora, cuando se reserva, entonces se rechaza: la mínima es 1 hora (RN-01)")
        void minimoUnaHora() {
            assertThatThrownBy(() -> Reserva.nueva(7L, 1L, MANANA, 18 * 60, 18 * 60, MetodoPago.EFECTIVO,
                    new BigDecimal("25.00"), AHORA, MINUTOS_EXPIRACION))
                    .isInstanceOf(ReservaInvalidaException.class)
                    .hasMessage("La reserva mínima es de 1 hora.");
        }

        @Test
        @DisplayName("dado un inicio que no cae en punto, como 18:30, cuando se reserva, entonces se rechaza: los bloques son de 1 hora (RN-01)")
        void bloquesDeUnaHora() {
            assertThatThrownBy(() -> Reserva.nueva(7L, 1L, MANANA, 18 * 60 + 30, 19 * 60 + 30, MetodoPago.EFECTIVO,
                    new BigDecimal("25"), AHORA, MINUTOS_EXPIRACION))
                    .isInstanceOf(ReservaInvalidaException.class)
                    .hasMessage("La reserva debe empezar y terminar en punto.");
            assertThatThrownBy(() -> Reserva.nueva(7L, 1L, MANANA, 18 * 60 + 15, 19 * 60 + 15, MetodoPago.EFECTIVO,
                    new BigDecimal("25"), AHORA, MINUTOS_EXPIRACION))
                    .isInstanceOf(ReservaInvalidaException.class);
        }

        @Test
        @DisplayName("dado el último bloque del día, cuando se reserva hasta las 24:00, entonces se acepta (RN-02b)")
        void hastaMedianoche() {
            Reserva r = Reserva.nueva(7L, 1L, MANANA, 23 * 60, 24 * 60, MetodoPago.EFECTIVO, new BigDecimal("25"), AHORA,
                    MINUTOS_EXPIRACION);

            assertThat(r.fin()).isEqualTo(Instant.parse("2026-11-30T05:00:00Z"));
        }
    }

    @Nested
    @DisplayName("Las nueve transiciones")
    class Transiciones {

        @Test
        @DisplayName("1 · PENDIENTE_COMPROBANTE → EN_VERIFICACION al subir el comprobante")
        void subirComprobante() {
            assertThat(nueva(MetodoPago.TRANSFERENCIA).subirComprobante(AHORA).getEstado()).isEqualTo(EstadoReserva.EN_VERIFICACION);
        }

        @Test
        @DisplayName("2 · EN_VERIFICACION → PAGADA al aprobar el comprobante")
        void aprobar() {
            Reserva r = nueva(MetodoPago.TRANSFERENCIA).subirComprobante(AHORA).aprobarComprobante();

            assertThat(r.getEstado()).isEqualTo(EstadoReserva.PAGADA);
        }

        @Test
        @DisplayName("3 · PAGADA → COMPLETADA cuando terminó el horario, y repetirlo no cambia nada")
        void completar() {
            Reserva pagada = nueva(MetodoPago.SALDO_FAVOR);
            Instant despues = pagada.fin().plusSeconds(1);

            Reserva completada = pagada.completar(despues);

            assertThat(completada.getEstado()).isEqualTo(EstadoReserva.COMPLETADA);
            assertThat(completada.completar(despues)).isSameAs(completada);
            assertThat(completada.bloqueaHorario()).isFalse();
        }

        @Test
        @DisplayName("4 · PENDIENTE_COMPROBANTE → EXPIRADA a los 15 minutos, y repetirlo no cambia nada (RN-05)")
        void expirar() {
            Reserva pendiente = nueva(MetodoPago.TRANSFERENCIA);

            assertThatThrownBy(() -> pendiente.expirar(AHORA.plus(Duration.ofMinutes(14))))
                    .isInstanceOf(ReservaInvalidaException.class);
            Reserva expirada = pendiente.expirar(AHORA.plus(Duration.ofMinutes(15)));

            assertThat(expirada.getEstado()).isEqualTo(EstadoReserva.EXPIRADA);
            assertThat(expirada.expirar(AHORA.plus(Duration.ofHours(1)))).isSameAs(expirada);
            assertThat(expirada.bloqueaHorario()).isFalse();
        }

        @Test
        @DisplayName("5 · EN_VERIFICACION → RECHAZADA con motivo; sin motivo no se puede (RN-06)")
        void rechazar() {
            Reserva enVerificacion = nueva(MetodoPago.TRANSFERENCIA).subirComprobante(AHORA);

            assertThatThrownBy(() -> enVerificacion.rechazarComprobante(" "))
                    .hasMessage("Escribe el motivo del rechazo.");
            Reserva rechazada = enVerificacion.rechazarComprobante(" El monto no coincide ");

            assertThat(rechazada.getEstado()).isEqualTo(EstadoReserva.RECHAZADA);
            assertThat(rechazada.getMotivoRechazo()).isEqualTo("El monto no coincide");
            assertThat(rechazada.bloqueaHorario()).isFalse();
        }

        @Test
        @DisplayName("dado un motivo de más de 300 caracteres, cuando se rechaza, entonces se pide uno más corto (RN-06)")
        void motivoMuyLargo() {
            Reserva enVerificacion = nueva(MetodoPago.TRANSFERENCIA).subirComprobante(AHORA);

            assertThatThrownBy(() -> enVerificacion.rechazarComprobante("x".repeat(Reserva.MOTIVO_MAXIMO + 1)))
                    .isInstanceOf(ReservaInvalidaException.class)
                    .hasMessage("El motivo del rechazo puede tener hasta 300 caracteres.");
            assertThat(enVerificacion.rechazarComprobante("x".repeat(Reserva.MOTIVO_MAXIMO)).getEstado())
                    .isEqualTo(EstadoReserva.RECHAZADA);
        }

        @Test
        @DisplayName("dada una reserva guardada, cuando cambia de estado, entonces conserva su versión para el bloqueo optimista")
        void conservaLaVersion() {
            Reserva guardada = Reserva.reconstituir(9L, 7L, 1L, MANANA, 18 * 60, 19 * 60, MetodoPago.TRANSFERENCIA,
                    new BigDecimal("25.00"), EstadoReserva.EN_VERIFICACION, AHORA, AHORA, null, 4L);

            assertThat(guardada.aprobarComprobante().getVersion()).isEqualTo(4L);
            assertThat(nueva(MetodoPago.TRANSFERENCIA).getVersion()).isZero();
        }

        @Test
        @DisplayName("6 · CONFIRMADA → PAGADA al registrar el pago en efectivo")
        void pagoEfectivo() {
            assertThat(nueva(MetodoPago.EFECTIVO).registrarPagoEfectivo().getEstado()).isEqualTo(EstadoReserva.PAGADA);
        }

        @Test
        @DisplayName("7 · CONFIRMADA → NO_ASISTIO al marcar la inasistencia desde la hora de inicio (RN-08)")
        void inasistencia() {
            Reserva confirmada = nueva(MetodoPago.EFECTIVO);
            Reserva r = confirmada.marcarInasistencia(confirmada.inicio());

            assertThat(r.getEstado()).isEqualTo(EstadoReserva.NO_ASISTIO);
            assertThat(r.bloqueaHorario()).isFalse();
        }

        @ParameterizedTest(name = "8 · {0} → CANCELADA con 3 horas o más de anticipación")
        @EnumSource(value = MetodoPago.class)
        @DisplayName("8 · PENDIENTE_COMPROBANTE, CONFIRMADA o PAGADA → CANCELADA dentro del plazo (RN-09)")
        void cancelarDentroDelPlazo(MetodoPago metodo) {
            Reserva r = nueva(metodo);
            Instant tresHorasAntes = r.inicio().minus(Duration.ofHours(HORAS_CANCELACION));

            assertThat(r.cancelar(tresHorasAntes, HORAS_CANCELACION).getEstado()).isEqualTo(EstadoReserva.CANCELADA);
        }

        @Test
        @DisplayName("9 · PAGADA → CANCELADA no se permite a menos de 3 horas del inicio (RN-09)")
        void cancelarFueraDePlazo() {
            Reserva pagada = nueva(MetodoPago.SALDO_FAVOR);
            Instant dosHorasAntes = pagada.inicio().minus(Duration.ofHours(2));

            assertThatThrownBy(() -> pagada.cancelar(dosHorasAntes, HORAS_CANCELACION))
                    .isInstanceOf(ReservaInvalidaException.class)
                    .hasMessage("Solo se puede cancelar hasta 3 horas antes del partido.");
        }
    }

    @Nested
    @DisplayName("Transiciones que no existen")
    class Invalidas {

        @Test
        @DisplayName("dada una reserva EN_VERIFICACION, cuando se cancela, entonces no se puede: el cliente debe esperar (RN-11)")
        void enVerificacionNoSeCancela() {
            Reserva enVerificacion = nueva(MetodoPago.TRANSFERENCIA).subirComprobante(AHORA);

            assertThatThrownBy(() -> enVerificacion.cancelar(AHORA, HORAS_CANCELACION))
                    .isInstanceOf(ReservaEnVerificacionException.class)
                    .hasFieldOrPropertyWithValue("codigo", "RESERVA_EN_VERIFICACION");
        }

        @Test
        @DisplayName("dada una transferencia, cuando el comprobante llega justo al vencer el plazo, entonces se rechaza (RN-05)")
        void comprobanteFueraDePlazo() {
            Reserva r = nueva(MetodoPago.TRANSFERENCIA);

            assertThat(r.plazoComprobanteVencido(r.getVenceComprobanteEn().minusSeconds(1))).isFalse();
            assertThat(r.plazoComprobanteVencido(r.getVenceComprobanteEn())).isTrue();
            assertThatThrownBy(() -> r.subirComprobante(r.getVenceComprobanteEn()))
                    .isInstanceOf(ReservaInvalidaException.class)
                    .hasFieldOrPropertyWithValue("codigo", "PLAZO_VENCIDO");
        }

        @Test
        @DisplayName("dada una reserva ya en verificación, cuando vence el plazo, entonces no cuenta como vencida (RN-05)")
        void enVerificacionNoVence() {
            Reserva r = nueva(MetodoPago.TRANSFERENCIA).subirComprobante(AHORA);

            assertThat(r.plazoComprobanteVencido(AHORA.plus(Duration.ofHours(1)))).isFalse();
        }

        @Test
        @DisplayName("dada una reserva en efectivo, cuando se sube un comprobante, entonces no se puede")
        void efectivoSinComprobante() {
            assertThatThrownBy(() -> nueva(MetodoPago.EFECTIVO).subirComprobante(AHORA))
                    .isInstanceOf(ReservaInvalidaException.class)
                    .hasFieldOrPropertyWithValue("codigo", "TRANSICION_INVALIDA");
        }

        @Test
        @DisplayName("dada una reserva por transferencia pendiente, cuando se aprueba sin comprobante, entonces no se puede")
        void aprobarSinComprobante() {
            assertThatThrownBy(() -> nueva(MetodoPago.TRANSFERENCIA).aprobarComprobante())
                    .isInstanceOf(ReservaInvalidaException.class);
        }

        @Test
        @DisplayName("dada una reserva cancelada, cuando se intenta volver a cancelar o pagar, entonces no se puede")
        void canceladaEsFinal() {
            Reserva cancelada = nueva(MetodoPago.EFECTIVO).cancelar(AHORA, HORAS_CANCELACION);

            assertThatThrownBy(() -> cancelada.cancelar(AHORA, HORAS_CANCELACION)).isInstanceOf(ReservaInvalidaException.class);
            assertThatThrownBy(cancelada::registrarPagoEfectivo).isInstanceOf(ReservaInvalidaException.class);
            assertThat(cancelada.bloqueaHorario()).isFalse();
        }

        @Test
        @DisplayName("dada una reserva pagada antes de terminar, cuando se completa, entonces no se puede")
        void completarAntesDeTiempo() {
            assertThatThrownBy(() -> nueva(MetodoPago.SALDO_FAVOR).completar(AHORA))
                    .hasMessage("La reserva todavía no termina.");
        }
    }

    @Test
    @DisplayName("dados todos los estados, cuando se pregunta cuáles ocupan el horario, entonces solo los 5 activos (RN-04, DERCAS 0.8)")
    void estadosQueBloquean() {
        assertThat(java.util.Arrays.stream(EstadoReserva.values()).filter(EstadoReserva::bloqueaHorario))
                .containsExactlyInAnyOrder(EstadoReserva.PENDIENTE_COMPROBANTE, EstadoReserva.EN_VERIFICACION,
                        EstadoReserva.CONFIRMADA, EstadoReserva.POR_CERRAR, EstadoReserva.PAGADA);
    }

    @Test
    @DisplayName("dada una reserva mañana a las 18:00, cuando se pregunta si se puede cancelar, entonces el límite es 15:00 y lo pagado vuelve solo si está pagada (RN-09)")
    void plazoYMontoDeCancelacion() {
        Reserva pendiente = nueva(MetodoPago.TRANSFERENCIA);
        Instant limite = pendiente.limiteCancelacion(HORAS_CANCELACION);

        assertThat(limite).isEqualTo(Instant.parse("2026-11-29T20:00:00Z"));
        assertThat(pendiente.sePuedeCancelar(limite, HORAS_CANCELACION)).isTrue();
        assertThat(pendiente.sePuedeCancelar(limite.plusSeconds(1), HORAS_CANCELACION)).isFalse();
        assertThat(pendiente.montoQueVuelveAlCancelar()).isZero();
        assertThat(pendiente.subirComprobante(AHORA).aprobarComprobante().montoQueVuelveAlCancelar())
                .isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("dada una reserva en verificación, cuando el cliente quiere cancelar, entonces queda marcada pero sigue en verificación (RN-11)")
    void cancelacionSolicitada() {
        Reserva enVerificacion = nueva(MetodoPago.TRANSFERENCIA).subirComprobante(AHORA);

        Reserva marcada = enVerificacion.solicitarCancelacion();

        assertThat(marcada.getEstado()).isEqualTo(EstadoReserva.EN_VERIFICACION);
        assertThat(marcada.isCancelacionSolicitada()).isTrue();
        assertThat(marcada.sePuedeCancelar(AHORA, HORAS_CANCELACION)).isFalse();
        assertThat(marcada.aprobarComprobante().isCancelacionSolicitada()).isTrue();
        assertThatThrownBy(() -> nueva(MetodoPago.TRANSFERENCIA).solicitarCancelacion())
                .isInstanceOf(ReservaInvalidaException.class);
    }

    @Test
    @DisplayName("dado un saldo de $10 en una reserva de $50, cuando se reserva por transferencia, entonces quedan $40 por pagar y el saldo vuelve si se cancela (RF-11)")
    void saldoParcial() {
        Reserva r = Reserva.nueva(7L, 1L, MANANA, 18 * 60, 20 * 60, MetodoPago.TRANSFERENCIA, new BigDecimal("50.00"),
                AHORA, MINUTOS_EXPIRACION, new BigDecimal("10"));

        assertThat(r.getEstado()).isEqualTo(EstadoReserva.PENDIENTE_COMPROBANTE);
        assertThat(r.getSaldoAplicado()).isEqualByComparingTo("10.00");
        assertThat(r.montoAPagar()).isEqualByComparingTo("40.00");
        assertThat(r.montoQueVuelveAlCancelar()).isEqualByComparingTo("10.00");
    }

    @Test
    @DisplayName("dado un saldo que cubre el total, cuando se reserva, entonces se paga con saldo y queda PAGADA sin nada por pagar (RF-11)")
    void saldoTotal() {
        Reserva r = Reserva.nueva(7L, 1L, MANANA, 18 * 60, 20 * 60, MetodoPago.EFECTIVO, new BigDecimal("50.00"),
                AHORA, MINUTOS_EXPIRACION, new BigDecimal("50.00"));

        assertThat(r.getEstado()).isEqualTo(EstadoReserva.PAGADA);
        assertThat(r.getMetodoPago()).isEqualTo(MetodoPago.SALDO_FAVOR);
        assertThat(r.montoAPagar()).isZero();
        assertThat(r.getVenceComprobanteEn()).isNull();
    }

    @Test
    @DisplayName("dado un saldo mayor que el total o negativo, cuando se reserva, entonces se rechaza (RN-10)")
    void saldoFueraDeRango() {
        assertThatThrownBy(() -> Reserva.nueva(7L, 1L, MANANA, 18 * 60, 19 * 60, MetodoPago.TRANSFERENCIA,
                new BigDecimal("25.00"), AHORA, MINUTOS_EXPIRACION, new BigDecimal("30")))
                .isInstanceOf(ReservaInvalidaException.class);
        assertThatThrownBy(() -> Reserva.nueva(7L, 1L, MANANA, 18 * 60, 19 * 60, MetodoPago.TRANSFERENCIA,
                new BigDecimal("25.00"), AHORA, MINUTOS_EXPIRACION, new BigDecimal("-1")))
                .isInstanceOf(ReservaInvalidaException.class);
        assertThatThrownBy(() -> Reserva.nueva(7L, 1L, MANANA, 18 * 60, 19 * 60, MetodoPago.SALDO_FAVOR,
                new BigDecimal("25.00"), AHORA, MINUTOS_EXPIRACION, new BigDecimal("5")))
                .hasMessageContaining("no alcanza");
    }

    @Nested
    @DisplayName("Efectivo que termina sin cerrarse (RF-10, RF-13, DERCAS 0.8)")
    class PorCerrar {

        @Test
        @DisplayName("dada una reserva en efectivo confirmada, cuando termina el horario, entonces queda POR_CERRAR y sigue ocupando el horario")
        void terminaSinCerrar() {
            Reserva confirmada = nueva(MetodoPago.EFECTIVO);

            Reserva r = confirmada.porCerrar(confirmada.fin());

            assertThat(r.getEstado()).isEqualTo(EstadoReserva.POR_CERRAR);
            assertThat(r.bloqueaHorario()).isTrue();
            assertThat(r.porCerrar(confirmada.fin())).isSameAs(r);
        }

        @Test
        @DisplayName("dada una reserva que todavía no termina, cuando se intenta dejar por cerrar, entonces se rechaza")
        void antesDelFin() {
            Reserva confirmada = nueva(MetodoPago.EFECTIVO);

            assertThatThrownBy(() -> confirmada.porCerrar(confirmada.fin().minusSeconds(1)))
                    .isInstanceOf(ReservaInvalidaException.class);
        }

        @Test
        @DisplayName("dada una reserva por cerrar, cuando se registra el pago, entonces queda COMPLETADA porque el horario ya pasó")
        void pagoDirectoACompletada() {
            Reserva confirmada = nueva(MetodoPago.EFECTIVO);

            assertThat(confirmada.porCerrar(confirmada.fin()).registrarPagoEfectivo().getEstado())
                    .isEqualTo(EstadoReserva.COMPLETADA);
        }

        @Test
        @DisplayName("dada una reserva por cerrar, cuando se marca «No asistió», entonces queda NO_ASISTIO (RN-08)")
        void inasistenciaPorCerrar() {
            Reserva confirmada = nueva(MetodoPago.EFECTIVO);

            assertThat(confirmada.porCerrar(confirmada.fin()).marcarInasistencia(confirmada.fin()).getEstado())
                    .isEqualTo(EstadoReserva.NO_ASISTIO);
        }

        @Test
        @DisplayName("dada una reserva en efectivo, cuando todavía no es la hora de inicio, entonces no se marca «No asistió» (RF-10)")
        void inasistenciaAntesDelInicio() {
            Reserva confirmada = nueva(MetodoPago.EFECTIVO);
            Instant unMinutoAntes = confirmada.inicio().minusSeconds(60);

            assertThat(confirmada.sePuedeMarcarInasistencia(unMinutoAntes)).isFalse();
            assertThat(confirmada.sePuedeMarcarInasistencia(confirmada.inicio())).isTrue();
            assertThatThrownBy(() -> confirmada.marcarInasistencia(unMinutoAntes))
                    .isInstanceOf(ReservaInvalidaException.class)
                    .hasFieldOrPropertyWithValue("codigo", "PARTIDO_NO_INICIA");
        }

        @Test
        @DisplayName("dada una reserva pagada o por transferencia, entonces no se puede cobrar en efectivo ni dejar por cerrar")
        void soloConfirmadas() {
            Reserva pagada = nueva(MetodoPago.SALDO_FAVOR);

            assertThat(pagada.sePuedeRegistrarPagoEfectivo()).isFalse();
            assertThat(pagada.sePuedeMarcarInasistencia(pagada.fin())).isFalse();
            assertThatThrownBy(() -> pagada.porCerrar(pagada.fin())).isInstanceOf(ReservaInvalidaException.class);
        }

        @Test
        @DisplayName("RN-07 cuenta CONFIRMADA y POR_CERRAR como efectivo por pagar")
        void cuentanParaRn07() {
            assertThat(EstadoReserva.efectivoPorPagar())
                    .containsExactlyInAnyOrder(EstadoReserva.CONFIRMADA, EstadoReserva.POR_CERRAR);
        }
    }
}
