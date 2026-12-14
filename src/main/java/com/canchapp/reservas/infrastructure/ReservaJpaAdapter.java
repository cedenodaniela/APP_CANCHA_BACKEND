package com.canchapp.reservas.infrastructure;

import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.HorarioOcupadoException;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.PaginaReservas;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.reservas.infrastructure.entity.BloqueReservadoEntity;
import com.canchapp.reservas.infrastructure.entity.BloqueReservadoJpa;
import com.canchapp.reservas.infrastructure.entity.ReservaEntity;
import com.canchapp.reservas.infrastructure.entity.ReservaJpa;
import com.canchapp.shared.infrastructure.ConfiguracionTiempo;
import com.canchapp.reservas.domain.ReservaModificadaException;
import com.canchapp.reservas.domain.ReservaCambiada;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Implementación JPA de {@link ReservaRepository} (RF-07).
 * <p>
 * La reserva y sus bloques se guardan en la misma transacción. Si el índice único parcial de V6
 * rechaza un bloque porque otra reserva activa ya lo tiene, se deshace todo y se lanza
 * {@link HorarioOcupadoException} (RN-04).
 * <p>
 * Al actualizar, la columna {@code version} rechaza un cambio hecho sobre una versión vieja de la
 * reserva (por ejemplo, dos administradores revisando el mismo comprobante) con
 * {@link ReservaModificadaException}.
 * <p>
 * Cada reserva guardada publica {@link ReservaCambiada}, que los clientes abiertos reciben por
 * WebSocket cuando la transacción se confirma (RNF-14).
 */
@Repository
public class ReservaJpaAdapter implements ReservaRepository {

    private final ReservaJpa reservas;
    private final BloqueReservadoJpa bloques;
    private final ApplicationEventPublisher eventos;

    public ReservaJpaAdapter(ReservaJpa reservas, BloqueReservadoJpa bloques, ApplicationEventPublisher eventos) {
        this.reservas = reservas;
        this.bloques = bloques;
        this.eventos = eventos;
    }

    @Override
    @Transactional
    public Reserva guardar(Reserva reserva) {
        try {
            ReservaEntity guardada = reservas.saveAndFlush(aEntidad(reserva));
            if (reserva.getId() == null) {
                List<BloqueReservadoEntity> nuevos = new ArrayList<>();
                for (int minuto = reserva.getMinutoInicio(); minuto < reserva.getMinutoFin();
                     minuto += Reserva.MINUTOS_BLOQUE) {
                    nuevos.add(new BloqueReservadoEntity(guardada.getId(), reserva.getCanchaId(), reserva.getFecha(),
                            minuto, reserva.bloqueaHorario()));
                }
                bloques.saveAllAndFlush(nuevos);
            } else {
                bloques.actualizarActivo(guardada.getId(), reserva.bloqueaHorario());
                bloques.flush();
            }
            Reserva resultado = aDominio(guardada);
            // Se entrega a los clientes abiertos solo si la transacción termina bien (RNF-14).
            eventos.publishEvent(ReservaCambiada.de(resultado));
            return resultado;
        } catch (DataIntegrityViolationException e) {
            // El índice ux_bloque_reservado_activo rechazó un bloque: otra reserva activa lo tiene.
            throw new HorarioOcupadoException();
        } catch (OptimisticLockingFailureException e) {
            throw new ReservaModificadaException();
        }
    }

    @Override
    public Optional<Reserva> buscar(Long id) {
        return reservas.findById(id).map(ReservaJpaAdapter::aDominio);
    }

    @Override
    public List<Reserva> buscarPendientesDeComprobante(Long clienteId) {
        return reservas.findByClienteIdAndEstadoOrderByVenceComprobanteAsc(clienteId, EstadoReserva.PENDIENTE_COMPROBANTE)
                .stream().map(ReservaJpaAdapter::aDominio).toList();
    }

    @Override
    public List<Reserva> buscarDeCliente(Long clienteId, Set<EstadoReserva> estados) {
        return reservas.findByClienteIdAndEstadoInOrderByFechaAscInicioMinutosAsc(clienteId, estados).stream()
                .map(ReservaJpaAdapter::aDominio).toList();
    }

    @Override
    public PaginaReservas buscarPaginaDeCliente(Long clienteId, Set<EstadoReserva> estados, int pagina, int tamano) {
        Slice<ReservaEntity> parte = reservas.findByClienteIdAndEstadoIn(clienteId, estados,
                PageRequest.of(pagina, tamano, Sort.by(Sort.Order.desc("fecha"), Sort.Order.desc("inicioMinutos"),
                        Sort.Order.desc("id"))));
        return new PaginaReservas(parte.getContent().stream().map(ReservaJpaAdapter::aDominio).toList(), pagina,
                parte.hasNext());
    }

    @Override
    public List<Reserva> buscarEnVerificacion() {
        return reservas.findByEstado(EstadoReserva.EN_VERIFICACION).stream().map(ReservaJpaAdapter::aDominio).toList();
    }

    @Override
    public List<Reserva> buscarPendientesQueVencenHasta(Instant limite) {
        return reservas.findByEstadoAndVenceComprobanteLessThanEqual(EstadoReserva.PENDIENTE_COMPROBANTE, aFecha(limite))
                .stream().map(ReservaJpaAdapter::aDominio).toList();
    }

    @Override
    public List<Reserva> buscarPorEstadosEntre(Set<EstadoReserva> estados, LocalDate desde, LocalDate hasta) {
        return reservas.findByEstadoInAndFechaBetween(estados, desde, hasta).stream()
                .map(ReservaJpaAdapter::aDominio).toList();
    }

    @Override
    public List<Reserva> buscarPorEstadoHasta(EstadoReserva estado, LocalDate hasta) {
        return reservas.findByEstadoAndFechaLessThanEqual(estado, hasta).stream()
                .map(ReservaJpaAdapter::aDominio).toList();
    }

    @Override
    public Set<Integer> minutosOcupados(Long canchaId, LocalDate fecha) {
        return new HashSet<>(bloques.minutosActivos(canchaId, fecha));
    }

    @Override
    public int contarActivasEnHorario(Long canchaId, LocalDate fecha, int minutoInicio, int minutoFin) {
        long total = canchaId == null
                ? bloques.contarReservasEnRangoDelComplejo(fecha, minutoInicio, minutoFin)
                : bloques.contarReservasEnRango(canchaId, fecha, minutoInicio, minutoFin);
        return Math.toIntExact(total);
    }

    @Override
    public int contarEfectivoPorPagar(Long clienteId) {
        return Math.toIntExact(reservas.countByClienteIdAndMetodoPagoAndEstadoIn(clienteId, MetodoPago.EFECTIVO,
                EstadoReserva.efectivoPorPagar()));
    }

    @Override
    public int contarInasistencias(Long clienteId) {
        return Math.toIntExact(reservas.countByClienteIdAndMetodoPagoAndEstado(clienteId, MetodoPago.EFECTIVO,
                EstadoReserva.NO_ASISTIO));
    }

    @Override
    public int contarActivasDeCancha(Long canchaId, LocalDate desde) {
        return Math.toIntExact(reservas.countByCanchaIdAndEstadoInAndFechaGreaterThanEqual(canchaId,
                EstadoReserva.activos(), desde));
    }

    static Reserva aDominio(ReservaEntity e) {
        return Reserva.reconstituir(e.getId(), e.getClienteId(), e.getCanchaId(), e.getFecha(), e.getInicioMinutos(),
                e.getFinMinutos(), e.getMetodoPago(), e.getTotal(), e.getEstado(), aInstante(e.getFechaCreacion()),
                aInstante(e.getVenceComprobante()), e.getMotivoRechazo(), e.getVersion() == null ? 0L : e.getVersion(),
                e.isCancelacionSolicitada(), e.getSaldoAplicado());
    }

    static ReservaEntity aEntidad(Reserva r) {
        ReservaEntity e = new ReservaEntity();
        e.setId(r.getId());
        e.setClienteId(r.getClienteId());
        e.setCanchaId(r.getCanchaId());
        e.setFecha(r.getFecha());
        e.setInicioMinutos(r.getMinutoInicio());
        e.setFinMinutos(r.getMinutoFin());
        e.setMetodoPago(r.getMetodoPago());
        e.setTotal(r.getTotal());
        e.setEstado(r.getEstado());
        e.setFechaCreacion(aFecha(r.getCreadaEn()));
        e.setVenceComprobante(aFecha(r.getVenceComprobanteEn()));
        e.setMotivoRechazo(r.getMotivoRechazo());
        e.setCancelacionSolicitada(r.isCancelacionSolicitada());
        e.setSaldoAplicado(r.getSaldoAplicado());
        // Una reserva nueva no lleva versión: la pone Hibernate al insertarla.
        e.setVersion(r.getId() == null ? null : r.getVersion());
        return e;
    }

    private static Instant aInstante(LocalDateTime fecha) {
        return fecha == null ? null : fecha.atZone(ConfiguracionTiempo.ZONA_COMPLEJO).toInstant();
    }

    private static LocalDateTime aFecha(Instant instante) {
        return instante == null ? null : LocalDateTime.ofInstant(instante, ConfiguracionTiempo.ZONA_COMPLEJO);
    }
}
