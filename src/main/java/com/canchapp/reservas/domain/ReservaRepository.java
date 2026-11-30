package com.canchapp.reservas.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Puerto de persistencia de las reservas (RF-07).
 * <p>
 * Guardar una reserva también guarda sus bloques de 30 minutos. Mientras la reserva ocupa el
 * horario, la base de datos impide que otra reserva activa tome los mismos bloques (RN-04).
 */
public interface ReservaRepository {

    /**
     * Crea la reserva con sus bloques o actualiza su estado. Si deja de ocupar el horario, sus
     * bloques quedan libres para otras reservas.
     *
     * @throws HorarioOcupadoException si otra reserva activa ya tiene alguno de los bloques (RN-04)
     */
    Reserva guardar(Reserva reserva);

    Optional<Reserva> buscar(Long id);

    /** Reservas del cliente que esperan su comprobante (RF-08), de la que vence antes a la que vence después. */
    List<Reserva> buscarPendientesDeComprobante(Long clienteId);

    /**
     * Reservas del cliente en alguno de esos estados, de la que empieza antes a la que empieza después
     * (RF-14: sus próximas reservas).
     */
    List<Reserva> buscarDeCliente(Long clienteId, Set<EstadoReserva> estados);

    /**
     * Una página de las reservas del cliente en alguno de esos estados, de la más reciente a la más
     * antigua (RF-14: su historial).
     *
     * @param pagina empieza en 0
     */
    PaginaReservas buscarPaginaDeCliente(Long clienteId, Set<EstadoReserva> estados, int pagina, int tamano);

    /** Reservas cuyo comprobante espera al administrador (RF-09). */
    List<Reserva> buscarEnVerificacion();

    /**
     * Reservas {@code PENDIENTE_COMPROBANTE} cuyo plazo vence en {@code limite} o antes (RF-13): con
     * {@code limite} = ahora son las vencidas; con ahora + 5 minutos, las que están por vencer.
     */
    List<Reserva> buscarPendientesQueVencenHasta(Instant limite);

    /** Reservas en alguno de esos estados con fecha entre {@code desde} y {@code hasta}, incluidas (RF-13). */
    List<Reserva> buscarPorEstadosEntre(Set<EstadoReserva> estados, LocalDate desde, LocalDate hasta);

    /** Reservas en ese estado con fecha hasta {@code hasta}, incluida: también las de días pasados (RF-13). */
    List<Reserva> buscarPorEstadoHasta(EstadoReserva estado, LocalDate hasta);

    /** Minuto de inicio de cada bloque ocupado por una reserva activa de esa cancha y fecha. */
    Set<Integer> minutosOcupados(Long canchaId, LocalDate fecha);

    /**
     * Reservas activas que tienen al menos un bloque en el rango.
     *
     * @param canchaId {@code null} para contar en todas las canchas
     */
    int contarActivasEnHorario(Long canchaId, LocalDate fecha, int minutoInicio, int minutoFin);

    /** Reservas del cliente en efectivo que siguen {@code CONFIRMADA}, por pagar en el complejo (RN-07). */
    int contarEfectivoPorPagar(Long clienteId);

    /** Reservas del cliente en efectivo que terminaron en {@code NO_ASISTIO} (RN-08). */
    int contarInasistencias(Long clienteId);

    /** Reservas activas de una cancha desde una fecha (para desactivarla, RF-04). */
    int contarActivasDeCancha(Long canchaId, LocalDate desde);
}
