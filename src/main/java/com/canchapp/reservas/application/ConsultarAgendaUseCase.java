package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.horarios.domain.Bloqueo;
import com.canchapp.horarios.domain.BloqueoRepository;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Agenda del día del administrador (RF-15): por cada cancha, las reservas de esa fecha en orden de hora,
 * con el cliente y su estado, y los bloqueos.
 * <p>
 * Muestra las reservas que ocupan o ocuparon el horario: pendientes, en verificación, confirmadas,
 * pagadas, completadas y no asistió. Las que lo liberaron (expiradas, rechazadas, canceladas) no
 * aparecen: en la cancha ese horario está libre.
 * <p>
 * Salen las canchas activas y también una inactiva si tiene reservas ese día, para que nada quede
 * escondido.
 */
public class ConsultarAgendaUseCase {

    /** Estados que se ven en la agenda: los que ocupan u ocuparon el horario. También los usa el tablero (RF-19). */
    public static final Set<EstadoReserva> EN_AGENDA = EnumSet.of(EstadoReserva.PENDIENTE_COMPROBANTE,
            EstadoReserva.EN_VERIFICACION, EstadoReserva.CONFIRMADA, EstadoReserva.POR_CERRAR, EstadoReserva.PAGADA,
            EstadoReserva.COMPLETADA, EstadoReserva.NO_ASISTIO);

    /** La agenda de una fecha. */
    public record Agenda(LocalDate fecha, List<CanchaDelDia> canchas) {
    }

    /** Una cancha con sus reservas y bloqueos del día, en orden de hora. */
    public record CanchaDelDia(Long canchaId, String nombre, boolean activa, List<ReservaDelDia> reservas,
                               List<Bloqueo> bloqueos) {
    }

    /**
     * Una reserva con el cliente al que hay que recibir y lo que el administrador puede hacer con ella.
     *
     * @param cobrable             se puede registrar ahora el pago en efectivo (RF-10)
     * @param inasistenciaMarcable se puede marcar ahora «No asistió»: ya pasó la hora de inicio (RN-08)
     */
    public record ReservaDelDia(Reserva reserva, String cliente, String telefono, boolean cobrable,
                                boolean inasistenciaMarcable) {
    }

    private final ReservaRepository reservas;
    private final CanchaRepository canchas;
    private final BloqueoRepository bloqueos;
    private final UsuarioRepository usuarios;
    private final Clock reloj;

    public ConsultarAgendaUseCase(ReservaRepository reservas, CanchaRepository canchas, BloqueoRepository bloqueos,
                                  UsuarioRepository usuarios, Clock reloj) {
        this.reservas = reservas;
        this.canchas = canchas;
        this.bloqueos = bloqueos;
        this.usuarios = usuarios;
        this.reloj = reloj;
    }

    /** @param fecha {@code null} para hoy */
    public Agenda ejecutar(LocalDate fecha) {
        LocalDate dia = fecha == null ? LocalDate.now(reloj) : fecha;
        List<Reserva> delDia = reservas.buscarPorEstadosEntre(EN_AGENDA, dia, dia);
        List<Bloqueo> bloqueosDelDia = bloqueos.findDesde(dia).stream().filter(b -> b.fecha().equals(dia)).toList();
        Map<Long, Optional<Usuario>> clientes = new HashMap<>();
        Instant ahora = reloj.instant();

        List<CanchaDelDia> resultado = canchas.findAll().stream()
                .filter(c -> c.isActiva() || delDia.stream().anyMatch(r -> Objects.equals(r.getCanchaId(), c.getId())))
                .sorted(Comparator.comparing(Cancha::getNombre))
                .map(c -> new CanchaDelDia(c.getId(), c.getNombre(), c.isActiva(),
                        delDia.stream()
                                .filter(r -> Objects.equals(r.getCanchaId(), c.getId()))
                                .sorted(Comparator.comparingInt(Reserva::getMinutoInicio))
                                .map(r -> conCliente(r, clientes, ahora))
                                .toList(),
                        bloqueosDelDia.stream()
                                .filter(b -> b.esDeTodoElComplejo() || Objects.equals(b.canchaId(), c.getId()))
                                .sorted(Comparator.comparingInt(b -> b.inicio().minutos()))
                                .toList()))
                .toList();
        return new Agenda(dia, resultado);
    }

    private ReservaDelDia conCliente(Reserva r, Map<Long, Optional<Usuario>> clientes, Instant ahora) {
        Optional<Usuario> cliente = clientes.computeIfAbsent(r.getClienteId(), usuarios::findById);
        return new ReservaDelDia(r,
                cliente.map(u -> (u.getNombre() + " " + u.getApellido()).trim()).orElse(""),
                cliente.map(Usuario::getTelefono).orElse(null),
                r.sePuedeRegistrarPagoEfectivo(), r.sePuedeMarcarInasistencia(ahora));
    }
}
