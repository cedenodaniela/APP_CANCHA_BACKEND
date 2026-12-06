package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaNoEncontradaException;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.configuracion.domain.PoliticaReserva;
import com.canchapp.horarios.domain.Bloqueo;
import com.canchapp.horarios.domain.BloqueoRepository;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.horarios.domain.HorarioDia;
import com.canchapp.horarios.domain.HorarioRepository;
import com.canchapp.horarios.domain.Tarifa;
import com.canchapp.horarios.domain.TarifaRepository;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Consulta de disponibilidad (RF-06).
 * <p>
 * Devuelve, para una fecha, los bloques de 1 hora de cada cancha activa con su estado (libre u
 * ocupado) y su precio (RN-03). El resultado se arma cruzando el horario de atención del día
 * (RN-02b), las tarifas del día (RN-03), los bloqueos de esa fecha (RF-05) y las reservas activas
 * (RF-07): un bloque queda ocupado si un bloqueo o una reserva activa lo cubre.
 * <p>
 * También devuelve las fechas que se pueden consultar (de hoy a hoy + {@code diasAnticipacion},
 * RN-02), para que la app arme su selector sin conocer la política.
 * <p>
 * No se devuelven los bloques que ya empezaron (si la fecha es hoy) ni los que no tienen tarifa:
 * ninguno de los dos se puede reservar.
 *
 * @see "RF-06 · consulta de disponibilidad"
 * @see "RN-02 · anticipación"
 * @see "RN-02b · horario de atención"
 * @see "RN-03 · tarifa"
 */
public class ConsultarDisponibilidadUseCase {

    /** La zona del complejo decide qué es «hoy» y qué bloque ya empezó (AGENTS.md §6). */
    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");

    /** La disponibilidad de una fecha y las fechas que se pueden consultar. */
    public record Disponibilidad(LocalDate fecha, List<LocalDate> fechasPermitidas, List<CanchaDisponible> canchas) {
    }

    /** Los bloques de una cancha en la fecha consultada. */
    public record CanchaDisponible(Long canchaId, String nombre, List<BloqueDisponible> bloques) {
    }

    /**
     * Por qué un bloque se puede o no reservar. Un bloqueo del administrador (RF-05) no es una reserva:
     * se muestra distinto para no confundir al cliente.
     */
    public enum EstadoBloque {
        LIBRE,
        /** Lo tiene una reserva activa (RN-04). */
        RESERVADO,
        /** Lo cerró el administrador (mantenimiento, evento). El motivo no se le muestra al cliente. */
        BLOQUEADO
    }

    /**
     * Un bloque de 1 hora con su estado y su precio (RN-01, RN-03).
     *
     * @param ocupado {@code true} si está reservado o bloqueado: no se puede elegir
     */
    public record BloqueDisponible(String inicio, String fin, boolean ocupado, BigDecimal precio, EstadoBloque estado) {
    }

    private final HorarioRepository horarios;
    private final TarifaRepository tarifas;
    private final BloqueoRepository bloqueos;
    private final ReservaRepository reservas;
    private final CanchaRepository canchas;
    private final ConfiguracionRepository configuracion;
    private final Clock reloj;

    public ConsultarDisponibilidadUseCase(HorarioRepository horarios, TarifaRepository tarifas,
                                          BloqueoRepository bloqueos, ReservaRepository reservas,
                                          CanchaRepository canchas, ConfiguracionRepository configuracion,
                                          Clock reloj) {
        this.horarios = horarios;
        this.tarifas = tarifas;
        this.bloqueos = bloqueos;
        this.reservas = reservas;
        this.canchas = canchas;
        this.configuracion = configuracion;
        this.reloj = reloj;
    }

    /**
     * @param canchaId {@code null} para todas las canchas activas; si no es nula debe existir y estar
     *                 activa
     * @param fecha    {@code null} para hoy; si no, de hoy a hoy + {@code diasAnticipacion}
     * @return los bloques del día por cancha; una cancha sin bloques si el día está cerrado
     * @throws ReservaInvalidaException    si la fecha está fuera de la anticipación (RN-02)
     * @throws CanchaNoEncontradaException si la cancha indicada no existe o no está activa
     */
    public Disponibilidad ejecutar(Long canchaId, LocalDate fecha) {
        PoliticaReserva politica = configuracion.obtener().politica();
        LocalDateTime ahora = LocalDateTime.ofInstant(reloj.instant(), ZONA);
        LocalDate hoy = ahora.toLocalDate();
        LocalDate consultada = fecha == null ? hoy : fecha;
        LocalDate ultima = hoy.plusDays(politica.diasAnticipacion());
        if (consultada.isBefore(hoy) || consultada.isAfter(ultima)) {
            throw ReservaInvalidaException.datos("Solo se puede consultar la disponibilidad de hoy hasta "
                    + politica.diasAnticipacion() + " días después.");
        }

        List<Cancha> consultadas = canchaId == null ? canchas.findActivas() : List.of(canchaActiva(canchaId));
        // Se leen una sola vez por consulta, no una vez por cancha ni por bloque (RNF-04).
        HorarioDia dia = horarios.obtener().del(consultada.getDayOfWeek());
        List<Tarifa> tarifasDelDia = tarifas.findAll().stream()
                .filter(tarifa -> tarifa.getDias().contains(consultada.getDayOfWeek()))
                .toList();
        List<Bloqueo> bloqueosDelDia = bloqueos.findDesde(consultada).stream()
                .filter(bloqueo -> bloqueo.fecha().equals(consultada))
                .toList();
        int primerMinutoLibre = consultada.equals(hoy) ? ahora.getHour() * 60 + ahora.getMinute() : 0;

        List<CanchaDisponible> resultado = consultadas.stream()
                .map(cancha -> new CanchaDisponible(cancha.getId(), cancha.getNombre(),
                        bloquesDe(cancha.getId(), consultada, dia, tarifasDelDia, bloqueosDelDia, primerMinutoLibre)))
                .toList();
        return new Disponibilidad(consultada, hoy.datesUntil(ultima.plusDays(1)).toList(), resultado);
    }

    /** Una cancha inactiva no se ofrece: para el cliente no existe (RF-04, RF-06). */
    private Cancha canchaActiva(Long canchaId) {
        return canchas.findById(canchaId)
                .filter(Cancha::isActiva)
                .orElseThrow(CanchaNoEncontradaException::new);
    }

    /**
     * Bloques del día para una cancha, de la apertura al cierre (RN-02b) en bloques de 1 hora
     * (RN-01). Salta los que ya empezaron y los que no tienen tarifa.
     */
    private List<BloqueDisponible> bloquesDe(Long canchaId, LocalDate fecha, HorarioDia dia, List<Tarifa> tarifasDelDia,
                                             List<Bloqueo> bloqueosDelDia, int primerMinutoLibre) {
        if (!dia.abierto()) {
            return List.of();
        }
        // Una sola consulta por cancha para las reservas activas, no una por bloque (RNF-04).
        Set<Integer> reservados = reservas.minutosOcupados(canchaId, fecha);
        List<Bloqueo> deLaCancha = bloqueosDelDia.stream()
                .filter(bloqueo -> bloqueo.esDeTodoElComplejo() || Objects.equals(bloqueo.canchaId(), canchaId))
                .toList();
        List<BloqueDisponible> bloques = new ArrayList<>();
        for (int inicio = dia.apertura().minutos(); inicio < dia.cierre().minutos(); inicio += HoraDelDia.MINUTOS_BLOQUE) {
            int fin = inicio + HoraDelDia.MINUTOS_BLOQUE;
            if (inicio < primerMinutoLibre) {
                continue;
            }
            Optional<BigDecimal> precio = precio(tarifasDelDia, inicio, fin);
            if (precio.isEmpty()) {
                continue;
            }
            HoraDelDia desde = new HoraDelDia(inicio);
            HoraDelDia hasta = new HoraDelDia(fin);
            // Un bloqueo manda sobre una reserva: no deberían coincidir (RF-05 no deja bloquear un
            // horario reservado), pero si coinciden, el bloque se muestra bloqueado.
            EstadoBloque estado = bloqueado(deLaCancha, inicio, fin) ? EstadoBloque.BLOQUEADO
                    : reservados.contains(inicio) ? EstadoBloque.RESERVADO : EstadoBloque.LIBRE;
            bloques.add(new BloqueDisponible(desde.texto(), hasta.texto(), estado != EstadoBloque.LIBRE, precio.get(),
                    estado));
        }
        return bloques;
    }

    /** Un bloque está ocupado si un bloqueo del día lo cubre, aunque sea en parte. */
    private static boolean bloqueado(List<Bloqueo> bloqueos, int inicio, int fin) {
        return bloqueos.stream().anyMatch(bloqueo -> bloqueo.inicio().minutos() < fin && inicio < bloqueo.fin().minutos());
    }

    /**
     * Cada bloque cuesta la tarifa por hora de su franja por la parte de hora que dura: con bloques de
     * 1 hora, la tarifa completa (RN-03). Las franjas empiezan y terminan en horas en punto y no se
     * superponen (RF-05), así que un bloque cae entero en una sola franja; una reserva que cruza dos
     * franjas suma cada hora con su precio.
     *
     * @return vacío si ninguna tarifa cubre el bloque
     */
    private static Optional<BigDecimal> precio(List<Tarifa> tarifasDelDia, int inicio, int fin) {
        return tarifasDelDia.stream()
                .filter(tarifa -> tarifa.getInicio().minutos() <= inicio && fin <= tarifa.getFin().minutos())
                .findFirst()
                .map(tarifa -> tarifa.getPrecioHora().multiply(BigDecimal.valueOf(fin - inicio))
                        .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP));
    }
}
