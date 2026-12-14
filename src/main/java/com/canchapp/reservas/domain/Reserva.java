package com.canchapp.reservas.domain;

import com.canchapp.shared.domain.ExcepcionNegocio;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Reserva de una cancha en bloques consecutivos de 1 hora (RF-07).
 * <p>
 * Java puro y sin setters: el estado cambia solo con los métodos de transición, que validan que
 * el cambio exista en el diagrama de estados (AGENTS.md §5) y devuelven una reserva nueva. Una
 * transición que no existe lanza {@link ReservaInvalidaException} con código {@code TRANSICION_INVALIDA}.
 * <p>
 * Los plazos (minutos para el comprobante, horas para cancelar) llegan como parámetros de
 * {@code PoliticaReserva}; nunca se escriben aquí (AGENTS.md §5).
 *
 * @see "RN-01 · bloques de 1 hora en punto, mínimo 1 bloque, consecutivos"
 * @see "RN-04 · nunca doble reserva"
 */
public final class Reserva {

    /** RN-01: un bloque dura 1 hora y empieza en punto. */
    public static final int MINUTOS_BLOQUE = 60;
    /** RN-01: la reserva mínima es de 1 hora (1 bloque). */
    public static final int BLOQUES_MINIMOS = 1;
    /** Largo máximo del motivo de rechazo (columna {@code motivo_rechazo}). */
    public static final int MOTIVO_MAXIMO = 300;

    /** Estados a los que solo se llega después de verificar el comprobante (o de pagar de otra forma). */
    private static final Set<EstadoReserva> YA_VERIFICADA =
            EnumSet.of(EstadoReserva.PAGADA, EstadoReserva.RECHAZADA, EstadoReserva.COMPLETADA);

    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");
    private static final BigDecimal CERO = BigDecimal.ZERO.setScale(2);

    private final Long id;
    private final Long clienteId;
    private final Long canchaId;
    private final LocalDate fecha;
    private final int minutoInicio;
    private final int minutoFin;
    private final MetodoPago metodoPago;
    private final BigDecimal total;
    private final EstadoReserva estado;
    private final Instant creadaEn;
    private final Instant venceComprobanteEn;
    private final String motivoRechazo;
    /**
     * Versión guardada, para el bloqueo optimista: si dos personas cambian la misma reserva a la vez
     * (dos administradores, o el cliente subiendo el comprobante mientras vence), la segunda no
     * pisa a la primera. La maneja el adaptador de persistencia.
     */
    private final long version;
    /**
     * El cliente intentó cancelar mientras el comprobante estaba en verificación (RN-11). La reserva no
     * se cancela; la marca le dice al administrador que la revise primero.
     */
    private final boolean cancelacionSolicitada;
    /**
     * Parte del total pagada con saldo a favor (RF-11). El resto se paga por transferencia o en efectivo;
     * si cubre todo, la reserva nace {@code PAGADA}. Vuelve al saldo si la reserva expira, se rechaza o
     * se cancela sin haberse pagado.
     */
    private final BigDecimal saldoAplicado;

    private Reserva(Long id, Long clienteId, Long canchaId, LocalDate fecha, int minutoInicio, int minutoFin,
                    MetodoPago metodoPago, BigDecimal total, EstadoReserva estado, Instant creadaEn,
                    Instant venceComprobanteEn, String motivoRechazo, long version, boolean cancelacionSolicitada,
                    BigDecimal saldoAplicado) {
        this.id = id;
        this.clienteId = clienteId;
        this.canchaId = canchaId;
        this.fecha = fecha;
        this.minutoInicio = minutoInicio;
        this.minutoFin = minutoFin;
        this.metodoPago = metodoPago;
        this.total = total;
        this.estado = estado;
        this.creadaEn = creadaEn;
        this.venceComprobanteEn = venceComprobanteEn;
        this.motivoRechazo = motivoRechazo;
        this.version = version;
        this.cancelacionSolicitada = cancelacionSolicitada;
        this.saldoAplicado = saldoAplicado == null ? CERO : saldoAplicado.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Crea una reserva nueva. Su primer estado depende de cómo paga:
     * <ul>
     *   <li>transferencia: {@code PENDIENTE_COMPROBANTE}, con {@code minutosExpiracion} para subir el comprobante (RN-05);</li>
     *   <li>efectivo: {@code CONFIRMADA} (RN-07 se valida en el caso de uso);</li>
     *   <li>saldo a favor que cubre el total: {@code PAGADA} directamente.</li>
     * </ul>
     *
     * @param minutoInicio minutos desde las 00:00, múltiplo de 30
     * @param minutoFin    minutos desde las 00:00, hasta 1440 (24:00)
     * @param total        calculado con las tarifas (RN-03), con escala 2
     * @param minutosExpiracion de {@code PoliticaReserva}; solo se usa con transferencia
     * @throws ReservaInvalidaException si los bloques no cumplen RN-01
     */
    public static Reserva nueva(Long clienteId, Long canchaId, LocalDate fecha, int minutoInicio, int minutoFin,
                                MetodoPago metodoPago, BigDecimal total, Instant ahora, int minutosExpiracion) {
        // Pagar con saldo a favor sin decir cuánto es pagar todo con saldo.
        BigDecimal saldo = metodoPago == MetodoPago.SALDO_FAVOR ? total : CERO;
        return nueva(clienteId, canchaId, fecha, minutoInicio, minutoFin, metodoPago, total, ahora, minutosExpiracion, saldo);
    }

    /**
     * Crea una reserva nueva usando parte del saldo a favor (RF-11). Si el saldo cubre el total, la
     * reserva se paga con saldo y nace {@code PAGADA}, cualquiera sea el método pedido; si no, la
     * diferencia se paga con {@code metodoPago} (DERCAS, proceso P5).
     *
     * @param saldoAplicado entre 0 y el total
     * @throws ReservaInvalidaException si el saldo es negativo o pasa del total, o si se pide pagar todo
     *                                  con saldo y no alcanza
     * @see #nueva(Long, Long, LocalDate, int, int, MetodoPago, BigDecimal, Instant, int)
     */
    public static Reserva nueva(Long clienteId, Long canchaId, LocalDate fecha, int minutoInicio, int minutoFin,
                                MetodoPago metodoPago, BigDecimal total, Instant ahora, int minutosExpiracion,
                                BigDecimal saldoAplicado) {
        Objects.requireNonNull(clienteId, "clienteId");
        Objects.requireNonNull(canchaId, "canchaId");
        Objects.requireNonNull(fecha, "fecha");
        Objects.requireNonNull(metodoPago, "metodoPago");
        validarBloques(minutoInicio, minutoFin);
        if (total == null || total.signum() <= 0) {
            throw ReservaInvalidaException.datos("El total de la reserva debe ser mayor que 0.");
        }
        BigDecimal saldo = saldoAplicado == null ? CERO : saldoAplicado.setScale(2, RoundingMode.HALF_UP);
        if (saldo.signum() < 0 || saldo.compareTo(total) > 0) {
            throw ReservaInvalidaException.datos("El saldo aplicado debe estar entre 0 y el total de la reserva.");
        }
        if (saldo.compareTo(total) == 0) {
            metodoPago = MetodoPago.SALDO_FAVOR;
        } else if (metodoPago == MetodoPago.SALDO_FAVOR) {
            throw ReservaInvalidaException.datos("Tu saldo a favor no alcanza para el total: elige cómo pagar la diferencia.");
        }
        EstadoReserva inicial = switch (metodoPago) {
            case TRANSFERENCIA -> EstadoReserva.PENDIENTE_COMPROBANTE;
            case EFECTIVO -> EstadoReserva.CONFIRMADA;
            case SALDO_FAVOR -> EstadoReserva.PAGADA;
        };
        Instant vence = metodoPago == MetodoPago.TRANSFERENCIA ? ahora.plus(Duration.ofMinutes(minutosExpiracion)) : null;
        return new Reserva(null, clienteId, canchaId, fecha, minutoInicio, minutoFin, metodoPago,
                total.setScale(2, RoundingMode.HALF_UP), inicial, ahora, vence, null, 0L, false, saldo);
    }

    /** Reconstruye una reserva guardada, con versión 0. Lo usan las pruebas. */
    public static Reserva reconstituir(Long id, Long clienteId, Long canchaId, LocalDate fecha, int minutoInicio,
                                       int minutoFin, MetodoPago metodoPago, BigDecimal total, EstadoReserva estado,
                                       Instant creadaEn, Instant venceComprobanteEn, String motivoRechazo) {
        return reconstituir(id, clienteId, canchaId, fecha, minutoInicio, minutoFin, metodoPago, total, estado,
                creadaEn, venceComprobanteEn, motivoRechazo, 0L);
    }

    /** Reconstruye una reserva guardada con su versión. Solo lo usan los adaptadores de persistencia. */
    public static Reserva reconstituir(Long id, Long clienteId, Long canchaId, LocalDate fecha, int minutoInicio,
                                       int minutoFin, MetodoPago metodoPago, BigDecimal total, EstadoReserva estado,
                                       Instant creadaEn, Instant venceComprobanteEn, String motivoRechazo,
                                       long version) {
        return reconstituir(id, clienteId, canchaId, fecha, minutoInicio, minutoFin, metodoPago, total, estado,
                creadaEn, venceComprobanteEn, motivoRechazo, version, false);
    }

    /** Reconstruye una reserva guardada con todos sus datos. Solo lo usan los adaptadores de persistencia. */
    public static Reserva reconstituir(Long id, Long clienteId, Long canchaId, LocalDate fecha, int minutoInicio,
                                       int minutoFin, MetodoPago metodoPago, BigDecimal total, EstadoReserva estado,
                                       Instant creadaEn, Instant venceComprobanteEn, String motivoRechazo,
                                       long version, boolean cancelacionSolicitada) {
        return reconstituir(id, clienteId, canchaId, fecha, minutoInicio, minutoFin, metodoPago, total, estado,
                creadaEn, venceComprobanteEn, motivoRechazo, version, cancelacionSolicitada, CERO);
    }

    /** Reconstruye una reserva guardada con todos sus datos, incluido el saldo aplicado (RF-11). */
    public static Reserva reconstituir(Long id, Long clienteId, Long canchaId, LocalDate fecha, int minutoInicio,
                                       int minutoFin, MetodoPago metodoPago, BigDecimal total, EstadoReserva estado,
                                       Instant creadaEn, Instant venceComprobanteEn, String motivoRechazo,
                                       long version, boolean cancelacionSolicitada, BigDecimal saldoAplicado) {
        return new Reserva(id, clienteId, canchaId, fecha, minutoInicio, minutoFin, metodoPago, total, estado,
                creadaEn, venceComprobanteEn, motivoRechazo, version, cancelacionSolicitada, saldoAplicado);
    }

    /** RN-01: bloques de 1 hora en punto, al menos 1, consecutivos dentro del mismo día. */
    static void validarBloques(int minutoInicio, int minutoFin) {
        if (minutoInicio < 0 || minutoFin > 24 * 60 || minutoInicio % MINUTOS_BLOQUE != 0 || minutoFin % MINUTOS_BLOQUE != 0) {
            throw ReservaInvalidaException.datos("La reserva debe empezar y terminar en punto.");
        }
        if ((minutoFin - minutoInicio) < BLOQUES_MINIMOS * MINUTOS_BLOQUE) {
            throw ReservaInvalidaException.datos("La reserva mínima es de 1 hora.");
        }
    }

    // ------------------------------------------------------------ Transiciones

    /**
     * PENDIENTE_COMPROBANTE → EN_VERIFICACION. El contador de RN-05 se detiene al subir el
     * comprobante, siempre que llegue antes de {@code venceComprobanteEn}.
     *
     * @throws ReservaInvalidaException {@code PLAZO_VENCIDO} si ya pasó el tiempo para subirlo;
     *                                  {@code TRANSICION_INVALIDA} si no está pendiente de comprobante
     * @see "RN-05 · minutos para subir el comprobante"
     */
    public Reserva subirComprobante(Instant ahora) {
        exigir(EstadoReserva.PENDIENTE_COMPROBANTE, "subir el comprobante de");
        if (plazoComprobanteVencido(ahora)) {
            throw new ReservaInvalidaException("PLAZO_VENCIDO",
                    "El tiempo para subir el comprobante terminó y el horario se liberó. Elige otro horario.",
                    ExcepcionNegocio.Tipo.CONFLICTO);
        }
        return con(EstadoReserva.EN_VERIFICACION, null);
    }

    /**
     * Si la reserva sigue esperando el comprobante pero ya pasó su plazo (RN-05). Mientras la tarea
     * de RF-13 no la expire, los casos de uso la expiran al consultarla.
     */
    public boolean plazoComprobanteVencido(Instant ahora) {
        return estado == EstadoReserva.PENDIENTE_COMPROBANTE && venceComprobanteEn != null
                && !ahora.isBefore(venceComprobanteEn);
    }

    /** EN_VERIFICACION → PAGADA: el administrador aprueba el comprobante (RF-09). */
    public Reserva aprobarComprobante() {
        exigirComprobanteSinVerificar();
        exigir(EstadoReserva.EN_VERIFICACION, "aprobar el comprobante de");
        return con(EstadoReserva.PAGADA, null);
    }

    /**
     * EN_VERIFICACION → RECHAZADA, con motivo obligatorio. El horario queda libre (RN-06).
     *
     * @see "RN-06 · rechazar exige un motivo"
     */
    public Reserva rechazarComprobante(String motivo) {
        exigirComprobanteSinVerificar();
        exigir(EstadoReserva.EN_VERIFICACION, "rechazar el comprobante de");
        if (motivo == null || motivo.isBlank()) {
            throw ReservaInvalidaException.datos("Escribe el motivo del rechazo.");
        }
        if (motivo.trim().length() > MOTIVO_MAXIMO) {
            throw ReservaInvalidaException.datos("El motivo del rechazo puede tener hasta " + MOTIVO_MAXIMO + " caracteres.");
        }
        return con(EstadoReserva.RECHAZADA, motivo.trim());
    }

    /**
     * PENDIENTE_COMPROBANTE → EXPIRADA, solo cuando pasó el tiempo para subir el comprobante (RN-05).
     * La llama la tarea programada de RF-13; es idempotente si ya expiró.
     */
    public Reserva expirar(Instant ahora) {
        if (estado == EstadoReserva.EXPIRADA) {
            return this;
        }
        exigir(EstadoReserva.PENDIENTE_COMPROBANTE, "expirar");
        if (ahora.isBefore(venceComprobanteEn)) {
            throw ReservaInvalidaException.datos("La reserva todavía tiene tiempo para subir el comprobante.");
        }
        return con(EstadoReserva.EXPIRADA, null);
    }

    /**
     * El administrador registra el pago en efectivo (RF-10): CONFIRMADA → PAGADA, o POR_CERRAR →
     * COMPLETADA, porque ese horario ya terminó y no hace falta esperar a la tarea de RF-13.
     */
    public Reserva registrarPagoEfectivo() {
        if (estado == EstadoReserva.POR_CERRAR) {
            return con(EstadoReserva.COMPLETADA, null);
        }
        exigir(EstadoReserva.CONFIRMADA, "registrar el pago en efectivo de");
        return con(EstadoReserva.PAGADA, null);
    }

    /**
     * CONFIRMADA o POR_CERRAR → NO_ASISTIO: el cliente no llegó a una reserva en efectivo (RN-08). Solo
     * desde la hora de inicio: antes todavía puede llegar (RF-10, DERCAS 0.8).
     *
     * @throws ReservaInvalidaException {@code PARTIDO_NO_INICIA} si todavía no es la hora de inicio
     */
    public Reserva marcarInasistencia(Instant ahora) {
        if (estado != EstadoReserva.POR_CERRAR) {
            exigir(EstadoReserva.CONFIRMADA, "marcar la inasistencia de");
        }
        if (ahora.isBefore(inicio())) {
            throw ReservaInvalidaException.partidoNoInicia();
        }
        return con(EstadoReserva.NO_ASISTIO, null);
    }

    /**
     * CONFIRMADA → POR_CERRAR cuando terminó el horario y nadie registró el pago ni la inasistencia
     * (DERCAS 0.8). La llama la tarea programada de RF-13; es idempotente si ya está por cerrar.
     */
    public Reserva porCerrar(Instant ahora) {
        if (estado == EstadoReserva.POR_CERRAR) {
            return this;
        }
        exigir(EstadoReserva.CONFIRMADA, "dejar por cerrar");
        if (ahora.isBefore(fin())) {
            throw ReservaInvalidaException.datos("La reserva todavía no termina.");
        }
        return con(EstadoReserva.POR_CERRAR, null);
    }

    /** Si el administrador puede registrar ahora el pago en efectivo (RF-10). La UI no lo calcula. */
    public boolean sePuedeRegistrarPagoEfectivo() {
        return estado == EstadoReserva.CONFIRMADA || estado == EstadoReserva.POR_CERRAR;
    }

    /** Si el administrador puede marcar ahora «No asistió» (RF-10, RN-08): desde la hora de inicio. */
    public boolean sePuedeMarcarInasistencia(Instant ahora) {
        return sePuedeRegistrarPagoEfectivo() && !ahora.isBefore(inicio());
    }

    /**
     * PAGADA → COMPLETADA cuando terminó el horario. La llama la tarea programada de RF-13; es
     * idempotente si ya está completada.
     */
    public Reserva completar(Instant ahora) {
        if (estado == EstadoReserva.COMPLETADA) {
            return this;
        }
        exigir(EstadoReserva.PAGADA, "completar");
        if (ahora.isBefore(fin())) {
            throw ReservaInvalidaException.datos("La reserva todavía no termina.");
        }
        return con(EstadoReserva.COMPLETADA, null);
    }

    /**
     * PENDIENTE_COMPROBANTE, CONFIRMADA o PAGADA → CANCELADA, hasta {@code horasPlazoCancelacion}
     * antes del inicio (RN-09). Una reserva EN_VERIFICACION no se cancela (RN-11): el caso de uso
     * avisa al administrador para que verifique el pago.
     *
     * @throws ReservaEnVerificacionException si está EN_VERIFICACION (RN-11)
     * @see "RN-09 · cancelación hasta 3 h antes (horasPlazoCancelacion)"
     * @see "RN-11 · una reserva EN_VERIFICACION no se puede cancelar"
     */
    public Reserva cancelar(Instant ahora, int horasPlazoCancelacion) {
        if (estado == EstadoReserva.EN_VERIFICACION) {
            throw new ReservaEnVerificacionException();
        }
        if (!CANCELABLES.contains(estado)) {
            throw ReservaInvalidaException.transicion(estado, "cancelar");
        }
        if (ahora.isAfter(limiteCancelacion(horasPlazoCancelacion))) {
            throw new ReservaInvalidaException("FUERA_DE_PLAZO",
                    "Solo se puede cancelar hasta " + horasPlazoCancelacion + " horas antes del partido.",
                    ExcepcionNegocio.Tipo.CONFLICTO);
        }
        return con(EstadoReserva.CANCELADA, null);
    }

    /**
     * Registra que el cliente quiso cancelar mientras el comprobante estaba en verificación (RN-11). La
     * reserva sigue {@code EN_VERIFICACION}; la marca avisa al administrador. Es idempotente.
     *
     * @throws ReservaInvalidaException si no está en verificación
     */
    public Reserva solicitarCancelacion() {
        exigir(EstadoReserva.EN_VERIFICACION, "pedir la cancelación de");
        return new Reserva(id, clienteId, canchaId, fecha, minutoInicio, minutoFin, metodoPago, total, estado,
                creadaEn, venceComprobanteEn, motivoRechazo, version, true, saldoAplicado);
    }

    // ------------------------------------------------------------ Consultas

    /** Estados desde los que se puede cancelar (RN-09). EN_VERIFICACION no (RN-11). */
    private static final Set<EstadoReserva> CANCELABLES = EnumSet.of(
            EstadoReserva.PENDIENTE_COMPROBANTE, EstadoReserva.CONFIRMADA, EstadoReserva.PAGADA);

    /** El último instante para cancelar: {@code horasPlazoCancelacion} antes del inicio (RN-09). */
    public Instant limiteCancelacion(int horasPlazoCancelacion) {
        return inicio().minus(Duration.ofHours(horasPlazoCancelacion));
    }

    /** Si el cliente puede cancelarla ahora (RN-09, RN-11). La app no calcula el plazo: lo pregunta. */
    public boolean sePuedeCancelar(Instant ahora, int horasPlazoCancelacion) {
        return CANCELABLES.contains(estado) && !ahora.isAfter(limiteCancelacion(horasPlazoCancelacion));
    }

    /**
     * Lo que vuelve como saldo a favor si se cancela (RN-09, RN-10): el total si ya está pagada; si no,
     * solo el saldo que se usó en ella (RF-11), porque el resto todavía no se pagó.
     */
    public BigDecimal montoQueVuelveAlCancelar() {
        return estado == EstadoReserva.PAGADA ? total : saldoAplicado;
    }

    /** Lo que falta pagar por transferencia o en efectivo: el total menos el saldo aplicado (RF-11). */
    public BigDecimal montoAPagar() {
        return total.subtract(saldoAplicado);
    }

    /** RN-04: si la reserva ocupa sus bloques. */
    public boolean bloqueaHorario() {
        return estado.bloqueaHorario();
    }

    public Instant inicio() {
        return fecha.atStartOfDay(ZONA).plusMinutes(minutoInicio).toInstant();
    }

    public Instant fin() {
        return fecha.atStartOfDay(ZONA).plusMinutes(minutoFin).toInstant();
    }

    /**
     * Si el comprobante ya se aprobó o rechazó, desde la app o desde el panel, se dice así y no con el
     * nombre del estado: es lo que ve el segundo administrador que intenta verificarlo (RF-20).
     */
    private void exigirComprobanteSinVerificar() {
        if (YA_VERIFICADA.contains(estado)) {
            throw ReservaInvalidaException.comprobanteYaVerificado();
        }
    }

    private void exigir(EstadoReserva esperado, String accion) {
        if (estado != esperado) {
            throw ReservaInvalidaException.transicion(estado, accion);
        }
    }

    private Reserva con(EstadoReserva nuevo, String motivo) {
        return new Reserva(id, clienteId, canchaId, fecha, minutoInicio, minutoFin, metodoPago, total, nuevo,
                creadaEn, venceComprobanteEn, motivo != null ? motivo : motivoRechazo, version, cancelacionSolicitada,
                saldoAplicado);
    }

    public Long getId() { return id; }
    public Long getClienteId() { return clienteId; }
    public Long getCanchaId() { return canchaId; }
    public LocalDate getFecha() { return fecha; }
    public int getMinutoInicio() { return minutoInicio; }
    public int getMinutoFin() { return minutoFin; }
    public MetodoPago getMetodoPago() { return metodoPago; }
    public BigDecimal getTotal() { return total; }
    public EstadoReserva getEstado() { return estado; }
    public Instant getCreadaEn() { return creadaEn; }
    public Instant getVenceComprobanteEn() { return venceComprobanteEn; }
    public String getMotivoRechazo() { return motivoRechazo; }
    public long getVersion() { return version; }
    public boolean isCancelacionSolicitada() { return cancelacionSolicitada; }
    public BigDecimal getSaldoAplicado() { return saldoAplicado; }
}
