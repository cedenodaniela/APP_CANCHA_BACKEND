package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.horarios.domain.Bloqueo;
import com.canchapp.horarios.domain.BloqueoRepository;
import com.canchapp.horarios.domain.HorarioDia;
import com.canchapp.horarios.domain.HorarioRepository;
import com.canchapp.horarios.domain.HorarioSemanal;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Agenda semanal del panel web (RF-19): de lunes a domingo, el horario de atención de cada día, las
 * canchas, sus reservas y los bloqueos.
 * <p>
 * Muestra las mismas reservas que la Agenda del día (RF-15, {@link ConsultarAgendaUseCase#EN_AGENDA}) y
 * las mismas canchas: las activas y una inactiva solo si tiene reservas esa semana. Cada reserva trae
 * resuelto si se puede cancelar ahora (RN-09, RN-11) y si tiene un comprobante que abrir: el panel no
 * calcula plazos ni estados.
 *
 * @see "RF-19 · Tablero y agenda semanal"
 */
public class ConsultarAgendaSemanalUseCase {

    /** Estados en los que la reserva tiene un comprobante de transferencia subido (RF-08, RF-09). */
    private static final Set<EstadoReserva> CON_COMPROBANTE = EnumSet.of(EstadoReserva.EN_VERIFICACION,
            EstadoReserva.PAGADA, EstadoReserva.COMPLETADA);

    /** La semana de {@code desde} (lunes) a {@code hasta} (domingo). */
    public record AgendaSemanal(LocalDate desde, LocalDate hasta, List<DiaSemana> dias, List<Cancha> canchas,
                                List<ReservaSemana> reservas, List<Bloqueo> bloqueos) {
    }

    /** El horario de atención de una fecha; {@code apertura} y {@code cierre} son {@code null} si cierra. */
    public record DiaSemana(LocalDate fecha, HorarioDia horario) {
    }

    /**
     * Una reserva con el cliente y lo que el panel puede hacer con ella.
     *
     * @param cancelable      el administrador puede cancelarla ahora (mismo plazo que RF-12)
     * @param tieneComprobante hay un comprobante de transferencia que se puede abrir (RF-20)
     * @param cobrable             se puede registrar ahora el pago en efectivo (RF-10)
     * @param inasistenciaMarcable se puede marcar ahora «No asistió»: ya pasó la hora de inicio (RN-08)
     */
    public record ReservaSemana(Reserva reserva, String cliente, String telefono, boolean cancelable,
                                boolean tieneComprobante, boolean cobrable, boolean inasistenciaMarcable) {
    }

    private final ReservaRepository reservas;
    private final CanchaRepository canchas;
    private final BloqueoRepository bloqueos;
    private final HorarioRepository horarios;
    private final UsuarioRepository usuarios;
    private final ConfiguracionRepository configuracion;
    private final Clock reloj;

    public ConsultarAgendaSemanalUseCase(ReservaRepository reservas, CanchaRepository canchas,
                                         BloqueoRepository bloqueos, HorarioRepository horarios,
                                         UsuarioRepository usuarios, ConfiguracionRepository configuracion,
                                         Clock reloj) {
        this.reservas = reservas;
        this.canchas = canchas;
        this.bloqueos = bloqueos;
        this.horarios = horarios;
        this.usuarios = usuarios;
        this.configuracion = configuracion;
        this.reloj = reloj;
    }

    /** @param fecha cualquier día de la semana que se quiere ver; {@code null} para la semana de hoy */
    public AgendaSemanal ejecutar(LocalDate fecha) {
        LocalDate dia = fecha == null ? LocalDate.now(reloj) : fecha;
        LocalDate desde = dia.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate hasta = desde.plusDays(6);
        Instant ahora = reloj.instant();
        int horasPlazo = configuracion.obtener().politica().horasPlazoCancelacion();

        List<Reserva> deLaSemana = reservas.buscarPorEstadosEntre(ConsultarAgendaUseCase.EN_AGENDA, desde, hasta);
        HorarioSemanal semana = horarios.obtener();
        List<DiaSemana> dias = desde.datesUntil(hasta.plusDays(1))
                .map(f -> new DiaSemana(f, semana.del(f.getDayOfWeek())))
                .toList();
        List<Cancha> visibles = canchas.findAll().stream()
                .filter(c -> c.isActiva()
                        || deLaSemana.stream().anyMatch(r -> Objects.equals(r.getCanchaId(), c.getId())))
                .sorted(Comparator.comparing(Cancha::getNombre))
                .toList();

        Map<Long, Optional<Usuario>> clientes = new HashMap<>();
        List<ReservaSemana> conCliente = deLaSemana.stream()
                .sorted(Comparator.comparing(Reserva::getFecha).thenComparingInt(Reserva::getMinutoInicio))
                .map(r -> {
                    Optional<Usuario> cliente = clientes.computeIfAbsent(r.getClienteId(), usuarios::findById);
                    return new ReservaSemana(r,
                            cliente.map(u -> (u.getNombre() + " " + u.getApellido()).trim()).orElse(""),
                            cliente.map(Usuario::getTelefono).orElse(null),
                            r.sePuedeCancelar(ahora, horasPlazo),
                            r.getMetodoPago() == MetodoPago.TRANSFERENCIA && CON_COMPROBANTE.contains(r.getEstado()),
                            r.sePuedeRegistrarPagoEfectivo(), r.sePuedeMarcarInasistencia(ahora));
                })
                .toList();
        List<Bloqueo> bloqueosDeLaSemana = bloqueos.findDesde(desde).stream()
                .filter(b -> !b.fecha().isAfter(hasta))
                .sorted(Comparator.comparing(Bloqueo::fecha).thenComparingInt(b -> b.inicio().minutos()))
                .toList();
        return new AgendaSemanal(desde, hasta, dias, visibles, conCliente, bloqueosDeLaSemana);
    }
}
