package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaNoEncontradaException;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.configuracion.domain.Complejo;
import com.canchapp.configuracion.domain.ConfiguracionComplejo;
import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.configuracion.domain.PoliticaReserva;
import com.canchapp.configuracion.domain.TipoCuenta;
import com.canchapp.horarios.domain.Bloqueo;
import com.canchapp.horarios.domain.BloqueoRepository;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.horarios.domain.HorarioDia;
import com.canchapp.horarios.domain.HorarioRepository;
import com.canchapp.horarios.domain.HorarioSemanal;
import com.canchapp.horarios.domain.Tarifa;
import com.canchapp.horarios.domain.TarifaRepository;
import com.canchapp.reservas.application.ConsultarDisponibilidadUseCase.BloqueDisponible;
import com.canchapp.reservas.application.ConsultarDisponibilidadUseCase.EstadoBloque;
import com.canchapp.reservas.application.ConsultarDisponibilidadUseCase.Disponibilidad;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Reservas · consulta de disponibilidad (RF-06)")
class ConsultarDisponibilidadUseCaseTest {

    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");
    /** 28/11/2026 a las 10:00 en Calceta: la hora de apertura, ningún bloque ha empezado. */
    private static final Instant APERTURA = Instant.parse("2026-11-28T15:00:00Z");
    private static final LocalDate HOY = LocalDate.of(2026, 11, 28);

    private HorarioRepository horarios;
    private TarifaRepository tarifas;
    private BloqueoRepository bloqueos;
    private ReservaRepository reservas;
    private CanchaRepository canchas;
    private ConfiguracionRepository configuracion;

    @BeforeEach
    void preparar() {
        horarios = mock(HorarioRepository.class);
        tarifas = mock(TarifaRepository.class);
        bloqueos = mock(BloqueoRepository.class);
        reservas = mock(ReservaRepository.class);
        canchas = mock(CanchaRepository.class);
        configuracion = mock(ConfiguracionRepository.class);
        when(configuracion.obtener()).thenReturn(new ConfiguracionComplejo(
                new Complejo("Complejo Deportivo Calceta", "Calceta", "0969908865", "Banco Pichincha", TipoCuenta.AHORROS,
                        "2201234567", "Complejo Deportivo Calceta"),
                new PoliticaReserva(15, 3, 1, 3, true), APERTURA));
        when(horarios.obtener()).thenReturn(semana(true));
        when(tarifas.findAll()).thenReturn(List.of(tarifa("10:00", "18:00", "20"), tarifa("18:00", "24:00", "25")));
        when(bloqueos.findDesde(any())).thenReturn(List.of());
        when(reservas.minutosOcupados(any(), any())).thenReturn(Set.of());
        when(canchas.findById(1L)).thenReturn(Optional.of(cancha(1L, "Cancha 1", true)));
    }

    private Disponibilidad consultar(Long canchaId, LocalDate fecha) {
        return consultar(APERTURA, canchaId, fecha);
    }

    private Disponibilidad consultar(Instant ahora, Long canchaId, LocalDate fecha) {
        return new ConsultarDisponibilidadUseCase(horarios, tarifas, bloqueos, reservas, canchas, configuracion,
                Clock.fixed(ahora, ZONA)).ejecutar(canchaId, fecha);
    }

    private static List<BloqueDisponible> bloquesDeLaPrimera(Disponibilidad d) {
        return d.canchas().get(0).bloques();
    }

    @Test
    @DisplayName("dada una cancha y una fecha permitida, cuando se consulta, entonces salen los 28 bloques libres con su precio (RF-06)")
    void consultaDisponibilidad() {
        Disponibilidad d = consultar(1L, HOY);

        assertThat(d.fecha()).isEqualTo(HOY);
        assertThat(d.canchas()).singleElement().satisfies(c -> {
            assertThat(c.canchaId()).isEqualTo(1L);
            assertThat(c.nombre()).isEqualTo("Cancha 1");
        });
        List<BloqueDisponible> bloques = bloquesDeLaPrimera(d);
        // De 10:00 a 24:00 en bloques de 1 hora (RN-01, RN-02b).
        assertThat(bloques).hasSize(14);
        assertThat(bloques.get(0)).isEqualTo(new BloqueDisponible("10:00", "11:00", false, new BigDecimal("20.00"), EstadoBloque.LIBRE));
        assertThat(bloques.get(13).fin()).isEqualTo("24:00");
    }

    @Test
    @DisplayName("dadas dos franjas, cuando se consulta, entonces cada hora cuesta la tarifa completa de su franja (RN-03)")
    void precioPorFranja() {
        List<BloqueDisponible> bloques = bloquesDeLaPrimera(consultar(1L, HOY));

        assertThat(bloques.get(7).inicio()).isEqualTo("17:00");
        assertThat(bloques.get(7).precio()).isEqualTo(new BigDecimal("20.00"));
        assertThat(bloques.get(8).inicio()).isEqualTo("18:00");
        assertThat(bloques.get(8).precio()).isEqualTo(new BigDecimal("25.00"));
    }

    @Test
    @DisplayName("dada una consulta sin fecha, cuando se ejecuta, entonces se consulta hoy y salen las fechas permitidas (RN-02)")
    void sinFechaEsHoy() {
        Disponibilidad d = consultar(1L, null);

        assertThat(d.fecha()).isEqualTo(HOY);
        assertThat(d.fechasPermitidas()).containsExactly(HOY, HOY.plusDays(1), HOY.plusDays(2), HOY.plusDays(3));
    }

    @Test
    @DisplayName("dada la hora actual, cuando se consulta hoy, entonces no salen los bloques que ya empezaron (RF-06)")
    void bloquesPasadosNoSeOfrecen() {
        // 12:10 en Calceta: el bloque 12:00–13:00 ya empezó.
        List<BloqueDisponible> bloques = bloquesDeLaPrimera(consultar(Instant.parse("2026-11-28T17:10:00Z"), 1L, HOY));

        assertThat(bloques.get(0).inicio()).isEqualTo("13:00");
        assertThat(bloques).hasSize(11);
    }

    @Test
    @DisplayName("dada la hora actual, cuando se consulta mañana, entonces salen todos los bloques")
    void mananaSalenTodos() {
        assertThat(bloquesDeLaPrimera(consultar(Instant.parse("2026-11-28T17:10:00Z"), 1L, HOY.plusDays(1)))).hasSize(14);
    }

    @Test
    @DisplayName("dado un bloqueo de 10:00 a 12:00, cuando se consulta, entonces esos dos bloques salen ocupados (RF-05)")
    void consultaConBloqueo() {
        when(bloqueos.findDesde(HOY)).thenReturn(List.of(
                new Bloqueo(5L, 1L, HOY, HoraDelDia.de("10:00", "la hora"), HoraDelDia.de("12:00", "la hora"),
                        "Mantenimiento", null)));

        List<BloqueDisponible> bloques = bloquesDeLaPrimera(consultar(1L, HOY));

        assertThat(bloques.subList(0, 2)).allSatisfy(b -> {
            assertThat(b.ocupado()).isTrue();
            assertThat(b.estado()).isEqualTo(EstadoBloque.BLOQUEADO);
        });
        assertThat(bloques.get(2).inicio()).isEqualTo("12:00");
        assertThat(bloques.get(2).ocupado()).isFalse();
    }

    @Test
    @DisplayName("dado un bloqueo de otra cancha, cuando se consulta, entonces no ocupa esta")
    void bloqueoDeOtraCancha() {
        when(bloqueos.findDesde(HOY)).thenReturn(List.of(
                new Bloqueo(5L, 2L, HOY, HoraDelDia.de("10:00", "la hora"), HoraDelDia.de("12:00", "la hora"),
                        "Mantenimiento", null)));

        assertThat(bloquesDeLaPrimera(consultar(1L, HOY))).noneMatch(BloqueDisponible::ocupado);
    }

    @Test
    @DisplayName("dada una reserva activa de 18:00 a 20:00, cuando se consulta, entonces esas dos horas salen ocupadas (RN-04)")
    void consultaConReservaActiva() {
        when(reservas.minutosOcupados(1L, HOY)).thenReturn(Set.of(18 * 60, 19 * 60));

        List<BloqueDisponible> bloques = bloquesDeLaPrimera(consultar(1L, HOY));

        assertThat(bloques).filteredOn(BloqueDisponible::ocupado).extracting(BloqueDisponible::inicio)
                .containsExactly("18:00", "19:00");
        assertThat(bloques).filteredOn(BloqueDisponible::ocupado).extracting(BloqueDisponible::estado)
                .containsOnly(EstadoBloque.RESERVADO);
    }

    @Test
    @DisplayName("dada una consulta sin cancha, cuando se ejecuta, entonces salen todas las canchas activas con su nombre")
    void todasLasCanchasActivas() {
        when(canchas.findActivas()).thenReturn(List.of(cancha(1L, "Cancha 1", true), cancha(2L, "Cancha 2", true)));

        Disponibilidad d = consultar(null, HOY);

        assertThat(d.canchas()).extracting(ConsultarDisponibilidadUseCase.CanchaDisponible::nombre)
                .containsExactly("Cancha 1", "Cancha 2");
        assertThat(d.canchas()).allSatisfy(c -> assertThat(c.bloques()).hasSize(14));
    }

    @Test
    @DisplayName("dado un día cerrado, cuando se consulta, entonces la cancha sale sin bloques")
    void diaCerrado() {
        when(horarios.obtener()).thenReturn(semana(false));

        assertThat(bloquesDeLaPrimera(consultar(1L, HOY))).isEmpty();
    }

    @Test
    @DisplayName("dada una franja sin tarifa, cuando se consulta, entonces sus bloques no se ofrecen")
    void sinTarifaNoSeOfrece() {
        when(tarifas.findAll()).thenReturn(List.of(tarifa("10:00", "18:00", "20")));

        List<BloqueDisponible> bloques = bloquesDeLaPrimera(consultar(1L, HOY));

        assertThat(bloques).hasSize(8);
        assertThat(bloques.get(7).fin()).isEqualTo("18:00");
    }

    @Test
    @DisplayName("dada una fecha pasada, cuando se consulta, entonces se rechaza (RN-02)")
    void fechaPasada() {
        assertThatThrownBy(() -> consultar(1L, HOY.minusDays(1)))
                .isInstanceOf(ReservaInvalidaException.class)
                .hasMessage("Solo se puede consultar la disponibilidad de hoy hasta 3 días después.");
    }

    @Test
    @DisplayName("dada una fecha más allá de la anticipación, cuando se consulta, entonces se rechaza (RN-02)")
    void fechaFueraDeAnticipacion() {
        assertThat(consultar(1L, HOY.plusDays(3)).fecha()).isEqualTo(HOY.plusDays(3));
        assertThatThrownBy(() -> consultar(1L, HOY.plusDays(4))).isInstanceOf(ReservaInvalidaException.class);
    }

    @Test
    @DisplayName("dada una cancha inactiva, cuando se consulta por su id, entonces no se encuentra (RF-04)")
    void canchaInactivaSeRechaza() {
        when(canchas.findById(1L)).thenReturn(Optional.of(cancha(1L, "Cancha 1", false)));

        assertThatThrownBy(() -> consultar(1L, HOY)).isInstanceOf(CanchaNoEncontradaException.class);
    }

    @Test
    @DisplayName("dada una cancha que no existe, cuando se consulta, entonces no se encuentra")
    void canchaInexistente() {
        when(canchas.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> consultar(9L, HOY)).isInstanceOf(CanchaNoEncontradaException.class);
    }

    private static HorarioSemanal semana(boolean abierto) {
        return HorarioSemanal.de(Arrays.stream(DayOfWeek.values())
                .map(d -> abierto
                        ? new HorarioDia(d, true, HoraDelDia.de("10:00", "la hora"), HoraDelDia.de("24:00", "la hora"))
                        : HorarioDia.cerrado(d))
                .toList());
    }

    private static Tarifa tarifa(String inicio, String fin, String precioHora) {
        return Tarifa.de(null, EnumSet.allOf(DayOfWeek.class), HoraDelDia.de(inicio, "la hora"),
                HoraDelDia.de(fin, "la hora"), new BigDecimal(precioHora));
    }

    private static Cancha cancha(Long id, String nombre, boolean activa) {
        return Cancha.reconstituir(id, nombre, "Césped sintético", 30, 50, null, activa, APERTURA, APERTURA);
    }
}
