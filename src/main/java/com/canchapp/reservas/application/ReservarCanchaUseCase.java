package com.canchapp.reservas.application;

import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.configuracion.domain.PoliticaReserva;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.reservas.application.ConsultarDisponibilidadUseCase.BloqueDisponible;
import com.canchapp.reservas.application.ConsultarDisponibilidadUseCase.CanchaDisponible;
import com.canchapp.reservas.domain.HorarioOcupadoException;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.ReglaEfectivo;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.reservas.domain.SaldoDeReservas;
import com.canchapp.shared.domain.Transacciones;
import com.canchapp.shared.domain.ExcepcionNegocio;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Reserva con bloqueo de horario (RF-07).
 * <p>
 * {@link #cotizar} valida los bloques y calcula el total sin guardar nada, para la pantalla de
 * confirmación; {@link #reservar} repite la validación y crea la reserva. Las dos usan la misma
 * disponibilidad de RF-06, así que el precio y lo que está libre se calculan en un solo lugar.
 * <p>
 * La validación previa no basta si dos clientes piden el mismo bloque a la vez: las dos solicitudes
 * pueden encontrarlo libre. Por eso la base de datos tiene la última palabra (índice único parcial
 * de V6) y la segunda recibe {@link HorarioOcupadoException} (RN-04).
 * <p>
 * Se paga por transferencia o en efectivo (RF-10). El efectivo tiene un límite de reservas activas
 * (RN-07) y se cierra tras una inasistencia si la política lo pide (RN-08); la cotización dice al
 * cliente qué métodos puede usar y por qué no los otros. El cliente puede usar su saldo a favor
 * (RF-11): se descuenta del total y la diferencia se paga con el método elegido; si cubre todo, la
 * reserva nace pagada. Guardar la reserva y descontar el saldo van en una sola transacción.
 *
 * @see "RN-01 · bloques de 30 min, mínimo 1 h, consecutivos"
 * @see "RN-03 · tarifa por franja"
 * @see "RN-04 · nunca doble reserva"
 * @see "RN-05 · minutos para subir el comprobante"
 * @see "RN-07 · máximo de reservas en efectivo"
 * @see "RN-08 · inasistencia en efectivo"
 */
public class ReservarCanchaUseCase {

    /**
     * Lo que se va a reservar, con el total que calcula el backend (RN-03) y los métodos de pago que
     * puede usar el cliente.
     */
    public record Cotizacion(Long canchaId, String cancha, LocalDate fecha, int minutoInicio, int minutoFin,
                             BigDecimal total, int minutosParaComprobante, List<OpcionPago> metodosPago,
                             BigDecimal saldoDisponible, BigDecimal saldoAplicable) {

        Cotizacion paraCliente(List<OpcionPago> metodos, BigDecimal saldo) {
            return new Cotizacion(canchaId, cancha, fecha, minutoInicio, minutoFin, total, minutosParaComprobante,
                    metodos, saldo, saldo.min(total));
        }

        /** Lo que quedaría por pagar si el cliente usa su saldo. */
        public BigDecimal montoConSaldo() {
            return total.subtract(saldoAplicable);
        }
    }

    /** Un método de pago y si el cliente puede usarlo ahora; si no, el motivo para mostrarle. */
    public record OpcionPago(MetodoPago metodo, boolean disponible, String motivo) {
    }

    /** La reserva creada y el nombre de su cancha, para responder sin otra consulta. */
    public record ReservaCreada(Reserva reserva, String cancha) {
    }

    private final ConsultarDisponibilidadUseCase disponibilidad;
    private final ReservaRepository reservas;
    private final ConfiguracionRepository configuracion;
    private final SaldoDeReservas saldo;
    private final Notificador notificador;
    private final Transacciones transacciones;
    private final Clock reloj;

    public ReservarCanchaUseCase(ConsultarDisponibilidadUseCase disponibilidad, ReservaRepository reservas,
                                 ConfiguracionRepository configuracion, SaldoDeReservas saldo,
                                 Notificador notificador, Transacciones transacciones, Clock reloj) {
        this.disponibilidad = disponibilidad;
        this.reservas = reservas;
        this.configuracion = configuracion;
        this.saldo = saldo;
        this.notificador = notificador;
        this.transacciones = transacciones;
        this.reloj = reloj;
    }

    /**
     * Valida los bloques y calcula el total, sin guardar nada.
     *
     * @param bloques inicio de cada bloque elegido («17:30»), en cualquier orden
     * @throws ReservaInvalidaException si falta un dato, los bloques no son consecutivos, son menos
     *                                  de 2 (RN-01) o alguno no se ofrece (pasado, fuera del horario,
     *                                  sin tarifa); o si la fecha está fuera de la anticipación (RN-02)
     * @throws HorarioOcupadoException  si alguno está reservado o bloqueado
     * @throws com.canchapp.canchas.domain.CanchaNoEncontradaException si la cancha no existe o está inactiva
     */
    public Cotizacion cotizar(Long canchaId, LocalDate fecha, List<String> bloques) {
        if (canchaId == null) {
            throw ReservaInvalidaException.datos("Elige la cancha.");
        }
        if (fecha == null) {
            throw ReservaInvalidaException.datos("Elige la fecha.");
        }
        TreeSet<Integer> minutos = minutos(bloques);
        if (minutos.size() < Reserva.BLOQUES_MINIMOS) {
            throw ReservaInvalidaException.datos("La reserva mínima es de 1 hora: elige al menos 2 bloques.");
        }
        if (minutos.last() - minutos.first() != (minutos.size() - 1) * Reserva.MINUTOS_BLOQUE) {
            throw ReservaInvalidaException.datos("Elige bloques seguidos, sin huecos entre ellos.");
        }

        CanchaDisponible cancha = disponibilidad.ejecutar(canchaId, fecha).canchas().get(0);
        Map<String, BloqueDisponible> ofrecidos = cancha.bloques().stream()
                .collect(Collectors.toMap(BloqueDisponible::inicio, Function.identity()));
        BigDecimal total = BigDecimal.ZERO;
        for (int minuto : minutos) {
            BloqueDisponible bloque = ofrecidos.get(new HoraDelDia(minuto).texto());
            if (bloque == null) {
                throw ReservaInvalidaException.datos("El bloque de las " + new HoraDelDia(minuto).texto()
                        + " no está disponible para reservar.");
            }
            if (bloque.ocupado()) {
                throw new HorarioOcupadoException();
            }
            total = total.add(bloque.precio());
        }
        return new Cotizacion(canchaId, cancha.nombre(), fecha, minutos.first(),
                minutos.last() + Reserva.MINUTOS_BLOQUE, total,
                configuracion.obtener().politica().minutosExpiracion(), List.of(), BigDecimal.ZERO.setScale(2),
                BigDecimal.ZERO.setScale(2));
    }

    /**
     * Cotiza para un cliente: además del total, los métodos de pago que puede usar (RF-10).
     *
     * @see #cotizar(Long, LocalDate, List)
     */
    public Cotizacion cotizar(Long clienteId, Long canchaId, LocalDate fecha, List<String> bloques) {
        return cotizar(canchaId, fecha, bloques).paraCliente(metodosPara(clienteId), saldo.disponible(clienteId));
    }

    /**
     * Transferencia siempre; efectivo según RN-07 y RN-08. El saldo a favor llega con RF-11.
     */
    List<OpcionPago> metodosPara(Long clienteId) {
        PoliticaReserva politica = configuracion.obtener().politica();
        Optional<String> sinEfectivo = ReglaEfectivo.motivoParaNoPermitir(
                reservas.contarEfectivoPorPagar(clienteId), politica.maxReservasEfectivo(),
                reservas.contarInasistencias(clienteId), politica.limitarTrasInasistencia());
        return List.of(
                new OpcionPago(MetodoPago.TRANSFERENCIA, true, null),
                new OpcionPago(MetodoPago.EFECTIVO, sinEfectivo.isEmpty(), sinEfectivo.orElse(null)));
    }

    /** Reserva por transferencia. @see #reservar(Long, Long, LocalDate, List, MetodoPago) */
    public ReservaCreada reservar(Long clienteId, Long canchaId, LocalDate fecha, List<String> bloques) {
        return reservar(clienteId, canchaId, fecha, bloques, MetodoPago.TRANSFERENCIA);
    }

    /**
     * Crea la reserva. Por transferencia queda {@code PENDIENTE_COMPROBANTE}, con
     * {@code minutosExpiracion} para subir el comprobante (RN-05); en efectivo queda
     * {@code CONFIRMADA} y se paga en el complejo (RF-10).
     *
     * @param metodo {@code null} es transferencia
     * @throws ReservaInvalidaException {@code EFECTIVO_NO_DISPONIBLE} si el cliente no puede pagar en
     *                                  efectivo (RN-07, RN-08), o si pide saldo a favor (RF-11)
     * @throws HorarioOcupadoException  si otro cliente tomó alguno de los bloques, aunque haya sido
     *                                  en el mismo instante (RN-04)
     * @see #cotizar
     */
    public ReservaCreada reservar(Long clienteId, Long canchaId, LocalDate fecha, List<String> bloques,
                                  MetodoPago metodo) {
        return reservar(clienteId, canchaId, fecha, bloques, metodo, false);
    }

    /**
     * Crea la reserva usando, si se pide, el saldo a favor (RF-11): se aplica lo que alcance hasta el total.
     * Si cubre todo, la reserva nace {@code PAGADA}; si no, la diferencia se paga con {@code metodo}.
     *
     * @param usarSaldo pedir {@code SALDO_FAVOR} como método también usa el saldo
     * @throws com.canchapp.reservas.domain.SaldoInsuficienteException si el saldo se usó en otra reserva en
     *                                                                 ese mismo instante
     * @see #reservar(Long, Long, LocalDate, List, MetodoPago)
     */
    public ReservaCreada reservar(Long clienteId, Long canchaId, LocalDate fecha, List<String> bloques,
                                  MetodoPago metodo, boolean usarSaldo) {
        MetodoPago elegido = metodo == null ? MetodoPago.TRANSFERENCIA : metodo;
        boolean conSaldo = usarSaldo || elegido == MetodoPago.SALDO_FAVOR;
        Cotizacion cotizacion = cotizar(canchaId, fecha, bloques);
        BigDecimal aplicado = conSaldo ? saldo.disponible(clienteId).min(cotizacion.total()) : BigDecimal.ZERO;
        boolean cubreTodo = aplicado.compareTo(cotizacion.total()) == 0;
        if (elegido == MetodoPago.EFECTIVO && !cubreTodo) {
            metodosPara(clienteId).stream()
                    .filter(o -> o.metodo() == MetodoPago.EFECTIVO && !o.disponible())
                    .findFirst()
                    .ifPresent(o -> {
                        throw new ReservaInvalidaException("EFECTIVO_NO_DISPONIBLE", o.motivo(),
                                ExcepcionNegocio.Tipo.CONFLICTO);
                    });
        }
        Instant ahora = reloj.instant();
        Reserva nueva = Reserva.nueva(clienteId, canchaId, fecha, cotizacion.minutoInicio(), cotizacion.minutoFin(),
                elegido, cotizacion.total(), ahora, cotizacion.minutosParaComprobante(), aplicado);
        Reserva guardada = transacciones.enTransaccion(() -> {
            Reserva r = reservas.guardar(nueva);
            if (aplicado.signum() > 0) {
                saldo.usar(clienteId, r.getId(), aplicado, ahora);
            }
            // RF-16: el administrador se entera de cada reserva nueva.
            notificador.notificarAdministradores(r.getId(), TipoAviso.NUEVA_RESERVA, "Nueva reserva",
                    cotizacion.cancha() + " · " + TextosAviso.horario(r) + ". Pago: "
                            + TextosAviso.metodo(r.getMetodoPago()) + ".", ahora);
            return r;
        });
        return new ReservaCreada(guardada, cotizacion.cancha());
    }

    /** Los bloques como minutos desde las 00:00, sin repetidos y ordenados. */
    private static TreeSet<Integer> minutos(List<String> bloques) {
        if (bloques == null || bloques.isEmpty()) {
            throw ReservaInvalidaException.datos("Elige los bloques que quieres reservar.");
        }
        TreeSet<Integer> minutos = new TreeSet<>();
        for (String bloque : bloques) {
            minutos.add(HoraDelDia.de(bloque, "el bloque").minutos());
        }
        return minutos;
    }
}
