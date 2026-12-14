package com.canchapp.reportes.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.horarios.domain.Bloqueo;
import com.canchapp.horarios.domain.BloqueoRepository;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.horarios.domain.HorarioDia;
import com.canchapp.horarios.domain.HorarioRepository;
import com.canchapp.horarios.domain.HorarioSemanal;
import com.canchapp.horarios.domain.Tarifa;
import com.canchapp.horarios.domain.TarifaRepository;
import com.canchapp.pagos.domain.SaldoRepository;
import com.canchapp.pagos.domain.TipoMovimientoSaldo;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Reportes del administrador (RF-17): ocupación, ingresos, cancelaciones e inasistencias de un rango de
 * fechas (DERCAS, proceso P8).
 * <p>
 * Las reservas se cuentan por su fecha de juego, igual que la Agenda del día (RF-15): así los números de
 * un día coinciden con lo que muestra la agenda de ese día.
 * <ul>
 *   <li><b>Ocupación:</b> horas reservadas sobre horas disponibles, en total, por cancha y por franja.
 *   Disponibles = horario de atención por cada cancha activa, menos los bloqueos. Reservadas = las
 *   reservas que ocupan u ocuparon el horario (las expiradas, rechazadas y canceladas lo liberaron).
 *   Las franjas son las de las tarifas (por ejemplo, 10:00–18:00 y 18:00–24:00); una reserva que cruza
 *   dos franjas cuenta en cada una lo que le toca.</li>
 *   <li><b>Ingresos:</b> de las reservas pagadas y completadas. Transferencia y efectivo es dinero
 *   cobrado; el saldo a favor aplicado va aparte, porque no es dinero nuevo (AGENTS.md §6).</li>
 *   <li><b>Cancelaciones:</b> cuántas y cuánto saldo a favor se acreditó por ellas (RN-09).</li>
 *   <li><b>Inasistencias:</b> cuántas y la lista de clientes que no llegaron (RN-08).</li>
 * </ul>
 */
public class GenerarReporteUseCase {

    /** Un reporte cubre como máximo este rango, para que la consulta sea rápida (RNF-04). */
    public static final int DIAS_MAXIMOS = 92;

    private static final BigDecimal CERO = BigDecimal.ZERO.setScale(2);
    private static final Set<EstadoReserva> OCUPARON = EnumSet.of(EstadoReserva.PENDIENTE_COMPROBANTE,
            EstadoReserva.EN_VERIFICACION, EstadoReserva.CONFIRMADA, EstadoReserva.POR_CERRAR, EstadoReserva.PAGADA,
            EstadoReserva.COMPLETADA, EstadoReserva.NO_ASISTIO);
    private static final Set<EstadoReserva> COBRADAS = EnumSet.of(EstadoReserva.PAGADA, EstadoReserva.COMPLETADA);

    public record Reporte(LocalDate desde, LocalDate hasta, Ocupacion ocupacion, List<OcupacionCancha> porCancha,
                          List<OcupacionFranja> porFranja, Ingresos ingresos, Conteos reservas, List<Dia> porDia,
                          List<ClienteInasistente> inasistentes) {
    }

    /** {@code porcentaje} con un decimal, de 0 a 100. */
    public record Ocupacion(BigDecimal horasDisponibles, BigDecimal horasReservadas, BigDecimal porcentaje) {
    }

    public record OcupacionCancha(Long canchaId, String nombre, Ocupacion ocupacion, List<OcupacionFranja> porFranja) {
    }

    /** Ocupación de una franja de las tarifas, con horas «HH:mm». */
    public record OcupacionFranja(String inicio, String fin, Ocupacion ocupacion) {
    }

    /** Un cliente que no llegó a una o más reservas del rango (RN-08). */
    public record ClienteInasistente(Long clienteId, String nombre, String telefono, int inasistencias) {
    }

    /** Una franja de las tarifas y los días en que aplica. */
    private record Franja(int inicio, int fin, Set<DayOfWeek> dias) {
    }

    /** {@code cobrado} = transferencias + efectivo. El saldo aplicado no es dinero nuevo y va aparte. */
    public record Ingresos(BigDecimal transferencias, BigDecimal efectivo, BigDecimal cobrado, BigDecimal saldoAplicado) {
    }

    public record Conteos(int pagadas, int canceladas, BigDecimal saldoPorCancelaciones, int expiradas,
                          int rechazadas, int inasistencias) {
    }

    /** Un día del rango: horas reservadas y dinero cobrado. */
    public record Dia(LocalDate fecha, BigDecimal horasReservadas, BigDecimal cobrado) {
    }

    private final ReservaRepository reservas;
    private final CanchaRepository canchas;
    private final HorarioRepository horarios;
    private final BloqueoRepository bloqueos;
    private final TarifaRepository tarifas;
    private final UsuarioRepository usuarios;
    private final SaldoRepository saldos;
    private final Clock reloj;

    public GenerarReporteUseCase(ReservaRepository reservas, CanchaRepository canchas, HorarioRepository horarios,
                                 BloqueoRepository bloqueos, TarifaRepository tarifas, UsuarioRepository usuarios,
                                 SaldoRepository saldos, Clock reloj) {
        this.reservas = reservas;
        this.canchas = canchas;
        this.horarios = horarios;
        this.bloqueos = bloqueos;
        this.tarifas = tarifas;
        this.usuarios = usuarios;
        this.saldos = saldos;
        this.reloj = reloj;
    }

    /**
     * @param desde {@code null} para hace 6 días (una semana con hoy)
     * @param hasta {@code null} para hoy
     * @throws ReservaInvalidaException si {@code desde} es después de {@code hasta} o el rango pasa de
     *                                  {@link #DIAS_MAXIMOS} días
     */
    public Reporte ejecutar(LocalDate desde, LocalDate hasta) {
        LocalDate fin = hasta == null ? LocalDate.now(reloj) : hasta;
        LocalDate inicio = desde == null ? fin.minusDays(6) : desde;
        if (inicio.isAfter(fin)) {
            throw ReservaInvalidaException.datos("La fecha inicial debe ser antes de la final.");
        }
        if (ChronoUnit.DAYS.between(inicio, fin) + 1 > DIAS_MAXIMOS) {
            throw ReservaInvalidaException.datos("Elige un rango de hasta " + DIAS_MAXIMOS + " días.");
        }

        List<Reserva> delRango = reservas.buscarPorEstadosEntre(EnumSet.allOf(EstadoReserva.class), inicio, fin);
        List<Cancha> activas = canchas.findActivas();
        HorarioSemanal semana = horarios.obtener();
        List<Bloqueo> bloqueosDelRango = bloqueos.findDesde(inicio).stream()
                .filter(b -> !b.fecha().isAfter(fin)).toList();

        List<Franja> franjas = franjas(tarifas.findAll());

        List<OcupacionCancha> porCancha = new ArrayList<>();
        int disponiblesTotal = 0;
        int reservadosTotal = 0;
        int[] disponiblesFranja = new int[franjas.size()];
        int[] reservadosFranja = new int[franjas.size()];
        for (Cancha c : activas) {
            List<Reserva> deLaCancha = delRango.stream().filter(r -> Objects.equals(r.getCanchaId(), c.getId())).toList();
            int disponibles = minutosDisponibles(c.getId(), inicio, fin, 0, HoraDelDia.MINUTOS_DIA, null, semana, bloqueosDelRango);
            int reservados = minutos(deLaCancha, r -> true);
            disponiblesTotal += disponibles;
            reservadosTotal += reservados;
            List<OcupacionFranja> deCancha = new ArrayList<>();
            for (int i = 0; i < franjas.size(); i++) {
                Franja f = franjas.get(i);
                int d = minutosDisponibles(c.getId(), inicio, fin, f.inicio(), f.fin(), f.dias(), semana, bloqueosDelRango);
                int r = minutosEnFranja(deLaCancha, f);
                disponiblesFranja[i] += d;
                reservadosFranja[i] += r;
                deCancha.add(aFranja(f, d, r));
            }
            porCancha.add(new OcupacionCancha(c.getId(), c.getNombre(), ocupacion(disponibles, reservados), deCancha));
        }
        List<OcupacionFranja> porFranja = new ArrayList<>();
        for (int i = 0; i < franjas.size(); i++) {
            porFranja.add(aFranja(franjas.get(i), disponiblesFranja[i], reservadosFranja[i]));
        }

        List<Reserva> cobradas = delRango.stream().filter(r -> COBRADAS.contains(r.getEstado())).toList();
        BigDecimal transferencias = sumar(cobradas, MetodoPago.TRANSFERENCIA);
        BigDecimal efectivo = sumar(cobradas, MetodoPago.EFECTIVO);
        BigDecimal saldoAplicado = cobradas.stream().map(Reserva::getSaldoAplicado).reduce(CERO, BigDecimal::add);

        List<Dia> porDia = inicio.datesUntil(fin.plusDays(1))
                .map(dia -> new Dia(dia, horas(minutos(delRango, r -> r.getFecha().equals(dia))),
                        cobradas.stream().filter(r -> r.getFecha().equals(dia) && r.getMetodoPago() != MetodoPago.SALDO_FAVOR)
                                .map(Reserva::montoAPagar).reduce(CERO, BigDecimal::add)))
                .toList();

        Map<EstadoReserva, Long> porEstado = delRango.stream()
                .collect(Collectors.groupingBy(Reserva::getEstado, Collectors.counting()));
        Conteos conteos = new Conteos(
                (int) (porEstado.getOrDefault(EstadoReserva.PAGADA, 0L) + porEstado.getOrDefault(EstadoReserva.COMPLETADA, 0L)),
                porEstado.getOrDefault(EstadoReserva.CANCELADA, 0L).intValue(),
                saldos.totalPorReservas(TipoMovimientoSaldo.CANCELACION,
                        delRango.stream().filter(r -> r.getEstado() == EstadoReserva.CANCELADA).map(Reserva::getId).toList()),
                porEstado.getOrDefault(EstadoReserva.EXPIRADA, 0L).intValue(),
                porEstado.getOrDefault(EstadoReserva.RECHAZADA, 0L).intValue(),
                porEstado.getOrDefault(EstadoReserva.NO_ASISTIO, 0L).intValue());

        return new Reporte(inicio, fin, ocupacion(disponiblesTotal, reservadosTotal), porCancha, porFranja,
                new Ingresos(transferencias, efectivo, transferencias.add(efectivo), saldoAplicado), conteos, porDia,
                inasistentes(delRango));
    }

    /** Los clientes con reservas «No asistió» en el rango, de más a menos inasistencias. */
    private List<ClienteInasistente> inasistentes(List<Reserva> delRango) {
        Map<Long, Long> porCliente = delRango.stream()
                .filter(r -> r.getEstado() == EstadoReserva.NO_ASISTIO)
                .collect(Collectors.groupingBy(Reserva::getClienteId, LinkedHashMap::new, Collectors.counting()));
        return porCliente.entrySet().stream()
                .map(e -> {
                    Usuario u = usuarios.findById(e.getKey()).orElse(null);
                    String nombre = u == null ? "Cliente " + e.getKey() : (u.getNombre() + " " + u.getApellido()).trim();
                    return new ClienteInasistente(e.getKey(), nombre, u == null ? null : u.getTelefono(),
                            e.getValue().intValue());
                })
                .sorted(Comparator.comparingInt(ClienteInasistente::inasistencias).reversed()
                        .thenComparing(ClienteInasistente::nombre))
                .toList();
    }

    /** Las franjas distintas de las tarifas, ordenadas por hora; cada una con los días en que aplica. */
    private static List<Franja> franjas(List<Tarifa> tarifas) {
        Map<List<Integer>, Set<DayOfWeek>> dias = new LinkedHashMap<>();
        tarifas.stream()
                .sorted(Comparator.comparing(Tarifa::getInicio).thenComparing(Tarifa::getFin))
                .forEach(t -> dias.computeIfAbsent(List.of(t.getInicio().minutos(), t.getFin().minutos()),
                        k -> EnumSet.noneOf(DayOfWeek.class)).addAll(t.getDias()));
        return dias.entrySet().stream()
                .map(e -> new Franja(e.getKey().get(0), e.getKey().get(1), e.getValue()))
                .toList();
    }

    private static OcupacionFranja aFranja(Franja f, int disponibles, int reservados) {
        return new OcupacionFranja(new HoraDelDia(f.inicio()).texto(), new HoraDelDia(f.fin()).texto(),
                ocupacion(disponibles, reservados));
    }

    /** Minutos de reservas que caen dentro de la franja, en los días en que aplica. */
    private static int minutosEnFranja(List<Reserva> reservas, Franja f) {
        return reservas.stream()
                .filter(r -> OCUPARON.contains(r.getEstado()))
                .filter(r -> f.dias().contains(r.getFecha().getDayOfWeek()))
                .mapToInt(r -> solape(r.getMinutoInicio(), r.getMinutoFin(), f.inicio(), f.fin()))
                .sum();
    }

    private static int solape(int inicioA, int finA, int inicioB, int finB) {
        return Math.max(0, Math.min(finA, finB) - Math.max(inicioA, inicioB));
    }

    /**
     * Minutos de atención de una cancha en el rango dentro de la ventana {@code [desde, hasta)}, menos los
     * bloqueos de esa cancha o de todo el complejo.
     *
     * @param dias los días de la semana que cuentan; {@code null} para todos
     */
    private static int minutosDisponibles(Long canchaId, LocalDate inicio, LocalDate fin, int desde, int hasta,
                                          Set<DayOfWeek> dias, HorarioSemanal semana, List<Bloqueo> bloqueos) {
        int total = 0;
        for (LocalDate dia = inicio; !dia.isAfter(fin); dia = dia.plusDays(1)) {
            HorarioDia horario = semana.del(dia.getDayOfWeek());
            if (!horario.abierto() || (dias != null && !dias.contains(dia.getDayOfWeek()))) {
                continue;
            }
            int apertura = Math.max(horario.apertura().minutos(), desde);
            int cierre = Math.min(horario.cierre().minutos(), hasta);
            if (cierre <= apertura) {
                continue;
            }
            int bloqueados = 0;
            LocalDate esteDia = dia;
            for (Bloqueo b : bloqueos) {
                if (b.fecha().equals(esteDia) && (b.esDeTodoElComplejo() || Objects.equals(b.canchaId(), canchaId))) {
                    bloqueados += solape(apertura, cierre, b.inicio().minutos(), b.fin().minutos());
                }
            }
            total += Math.max(0, cierre - apertura - bloqueados);
        }
        return total;
    }

    private static int minutos(List<Reserva> reservas, Predicate<Reserva> filtro) {
        return reservas.stream()
                .filter(r -> OCUPARON.contains(r.getEstado()))
                .filter(filtro)
                .mapToInt(r -> r.getMinutoFin() - r.getMinutoInicio())
                .sum();
    }

    /** Lo cobrado con ese método: lo que faltaba pagar después del saldo aplicado. */
    private static BigDecimal sumar(List<Reserva> cobradas, MetodoPago metodo) {
        return cobradas.stream().filter(r -> r.getMetodoPago() == metodo).map(Reserva::montoAPagar)
                .reduce(CERO, BigDecimal::add);
    }

    private static Ocupacion ocupacion(int disponibles, int reservados) {
        BigDecimal porcentaje = disponibles == 0 ? BigDecimal.ZERO.setScale(1)
                : BigDecimal.valueOf(reservados * 100L).divide(BigDecimal.valueOf(disponibles), 1, RoundingMode.HALF_UP);
        return new Ocupacion(horas(disponibles), horas(reservados), porcentaje);
    }

    private static BigDecimal horas(int minutos) {
        return BigDecimal.valueOf(minutos).divide(BigDecimal.valueOf(60), 1, RoundingMode.HALF_UP);
    }
}
