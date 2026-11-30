package com.canchapp.reservas.application;

import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.reservas.application.ConsultarDisponibilidadUseCase.BloqueDisponible;
import com.canchapp.reservas.application.ConsultarDisponibilidadUseCase.CanchaDisponible;
import com.canchapp.reservas.domain.HorarioOcupadoException;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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
 * En la iteración 2 solo se paga por transferencia; efectivo y saldo a favor llegan con RF-10 y
 * RF-11.
 *
 * @see "RN-01 · bloques de 30 min, mínimo 1 h, consecutivos"
 * @see "RN-03 · tarifa por franja"
 * @see "RN-04 · nunca doble reserva"
 * @see "RN-05 · minutos para subir el comprobante"
 */
public class ReservarCanchaUseCase {

    /** Lo que se va a reservar, con el total que calcula el backend (RN-03). */
    public record Cotizacion(Long canchaId, String cancha, LocalDate fecha, int minutoInicio, int minutoFin,
                             BigDecimal total, int minutosParaComprobante) {
    }

    /** La reserva creada y el nombre de su cancha, para responder sin otra consulta. */
    public record ReservaCreada(Reserva reserva, String cancha) {
    }

    private final ConsultarDisponibilidadUseCase disponibilidad;
    private final ReservaRepository reservas;
    private final ConfiguracionRepository configuracion;
    private final Clock reloj;

    public ReservarCanchaUseCase(ConsultarDisponibilidadUseCase disponibilidad, ReservaRepository reservas,
                                 ConfiguracionRepository configuracion, Clock reloj) {
        this.disponibilidad = disponibilidad;
        this.reservas = reservas;
        this.configuracion = configuracion;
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
                configuracion.obtener().politica().minutosExpiracion());
    }

    /**
     * Crea la reserva por transferencia en {@code PENDIENTE_COMPROBANTE}, con
     * {@code minutosExpiracion} para subir el comprobante (RN-05).
     *
     * @throws HorarioOcupadoException si otro cliente tomó alguno de los bloques, aunque haya sido
     *                                 en el mismo instante (RN-04)
     * @see #cotizar
     */
    public ReservaCreada reservar(Long clienteId, Long canchaId, LocalDate fecha, List<String> bloques) {
        Cotizacion cotizacion = cotizar(canchaId, fecha, bloques);
        Reserva nueva = Reserva.nueva(clienteId, canchaId, fecha, cotizacion.minutoInicio(), cotizacion.minutoFin(),
                MetodoPago.TRANSFERENCIA, cotizacion.total(), reloj.instant(), cotizacion.minutosParaComprobante());
        return new ReservaCreada(reservas.guardar(nueva), cotizacion.cancha());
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
