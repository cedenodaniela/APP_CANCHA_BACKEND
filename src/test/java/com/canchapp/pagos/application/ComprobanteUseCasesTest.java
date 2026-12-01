package com.canchapp.pagos.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.pagos.domain.Comprobante;
import com.canchapp.pagos.domain.ComprobanteNoEncontradoException;
import com.canchapp.pagos.domain.ComprobanteRepository;
import com.canchapp.reservas.application.TextosAviso;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaNoEncontradaException;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.shared.domain.imagenes.AlmacenamientoImagenes;
import com.canchapp.shared.domain.imagenes.ConvertidorWebp;
import com.canchapp.shared.domain.imagenes.ImagenInvalidaException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Pagos · comprobante de transferencia (RF-08)")
class ComprobanteUseCasesTest {

    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");
    private static final Instant CREADA = Instant.parse("2026-11-28T15:00:00Z");
    private static final Long CLIENTE = 7L;
    private static final Long OTRO = 8L;
    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};
    private static final byte[] WEBP = {9, 9, 9};

    private ReservaRepository reservas;
    private ComprobanteRepository comprobantes;
    private ConvertidorWebp convertidor;
    private AlmacenamientoImagenes almacenamiento;
    private CanchaRepository canchas;
    private Notificador notificador;

    @BeforeEach
    void preparar() {
        canchas = mock(CanchaRepository.class);
        notificador = mock(Notificador.class);
        when(canchas.findById(1L)).thenReturn(Optional.of(
                Cancha.reconstituir(1L, "Cancha 1", "Sintético", 30, 50, null, true, CREADA, CREADA)));
        reservas = mock(ReservaRepository.class);
        comprobantes = mock(ComprobanteRepository.class);
        convertidor = mock(ConvertidorWebp.class);
        almacenamiento = mock(AlmacenamientoImagenes.class);
        when(convertidor.convertir(any())).thenReturn(WEBP);
        when(almacenamiento.guardar(WEBP)).thenReturn("clave.webp");
        when(reservas.guardar(any())).thenAnswer(inv -> inv.getArgument(0));
        when(comprobantes.guardar(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    /** Reserva 9 del cliente 7, creada a las 10:00 con 15 minutos para el comprobante. */
    private static Reserva pendiente() {
        Reserva nueva = Reserva.nueva(CLIENTE, 1L, LocalDate.of(2026, 11, 29), 18 * 60, 19 * 60,
                MetodoPago.TRANSFERENCIA, new BigDecimal("25.00"), CREADA, 15);
        return Reserva.reconstituir(9L, nueva.getClienteId(), nueva.getCanchaId(), nueva.getFecha(),
                nueva.getMinutoInicio(), nueva.getMinutoFin(), nueva.getMetodoPago(), nueva.getTotal(),
                nueva.getEstado(), nueva.getCreadaEn(), nueva.getVenceComprobanteEn(), null);
    }

    private SubirComprobanteUseCase subirA(Instant ahora) {
        return new SubirComprobanteUseCase(reservas, comprobantes, convertidor, almacenamiento,
                new TextosAviso(canchas), notificador, Clock.fixed(ahora, ZONA));
    }

    @Nested
    @DisplayName("Al subirlo")
    class Subir {

        @Test
        @DisplayName("dado un PNG dentro del plazo, cuando el dueño lo sube, entonces se guarda en WebP y la reserva queda EN_VERIFICACION (RN-05)")
        void subeDentroDelPlazo() {
            when(reservas.buscar(9L)).thenReturn(Optional.of(pendiente()));
            Instant ahora = CREADA.plus(Duration.ofMinutes(10));

            Reserva r = subirA(ahora).ejecutar(9L, CLIENTE, PNG);

            assertThat(r.getEstado()).isEqualTo(EstadoReserva.EN_VERIFICACION);
            ArgumentCaptor<Comprobante> guardado = ArgumentCaptor.forClass(Comprobante.class);
            verify(comprobantes).guardar(guardado.capture());
            assertThat(guardado.getValue().reservaId()).isEqualTo(9L);
            assertThat(guardado.getValue().claveImagen()).isEqualTo("clave.webp");
            assertThat(guardado.getValue().subidoEn()).isEqualTo(ahora);
            verify(notificador).notificarAdministradores(eq(9L), eq(TipoAviso.COMPROBANTE_POR_VERIFICAR),
                    eq("Comprobante por verificar"), argThat(m -> m.startsWith("Cancha 1 · domingo 29 de noviembre")),
                    eq(ahora));
        }

        @Test
        @DisplayName("dada la reserva de otro cliente, cuando intenta subir el comprobante, entonces no la encuentra (RNF-03)")
        void otroCliente() {
            when(reservas.buscar(9L)).thenReturn(Optional.of(pendiente()));

            assertThatThrownBy(() -> subirA(CREADA).ejecutar(9L, OTRO, PNG))
                    .isInstanceOf(ReservaNoEncontradaException.class);
            verify(almacenamiento, never()).guardar(any());
        }

        @Test
        @DisplayName("dado un archivo que no es JPG ni PNG, cuando se sube, entonces se rechaza")
        void imagenInvalida() {
            when(reservas.buscar(9L)).thenReturn(Optional.of(pendiente()));

            assertThatThrownBy(() -> subirA(CREADA).ejecutar(9L, CLIENTE, new byte[]{1, 2, 3}))
                    .isInstanceOf(ImagenInvalidaException.class);
        }

        @Test
        @DisplayName("dado que pasaron los 15 minutos, cuando se sube, entonces la reserva expira, el horario se libera y se avisa PLAZO_VENCIDO (RN-05)")
        void fueraDePlazo() {
            when(reservas.buscar(9L)).thenReturn(Optional.of(pendiente()));

            assertThatThrownBy(() -> subirA(CREADA.plus(Duration.ofMinutes(15))).ejecutar(9L, CLIENTE, PNG))
                    .isInstanceOf(ReservaInvalidaException.class)
                    .hasFieldOrPropertyWithValue("codigo", "PLAZO_VENCIDO");
            ArgumentCaptor<Reserva> guardada = ArgumentCaptor.forClass(Reserva.class);
            verify(reservas).guardar(guardada.capture());
            assertThat(guardada.getValue().getEstado()).isEqualTo(EstadoReserva.EXPIRADA);
            verify(almacenamiento, never()).guardar(any());
        }

        @Test
        @DisplayName("dada una reserva que ya está en verificación, cuando se sube otro comprobante, entonces no se acepta")
        void yaEnVerificacion() {
            when(reservas.buscar(9L)).thenReturn(Optional.of(pendiente().subirComprobante(CREADA)));

            assertThatThrownBy(() -> subirA(CREADA).ejecutar(9L, CLIENTE, PNG))
                    .isInstanceOf(ReservaInvalidaException.class)
                    .hasFieldOrPropertyWithValue("codigo", "TRANSICION_INVALIDA");
        }

        @Test
        @DisplayName("dado un error al guardar el comprobante, cuando se sube, entonces se borra la imagen para no dejar archivos sueltos")
        void limpiaLaImagen() {
            when(reservas.buscar(9L)).thenReturn(Optional.of(pendiente()));
            doThrow(new IllegalStateException("base caída")).when(comprobantes).guardar(any());

            assertThatThrownBy(() -> subirA(CREADA).ejecutar(9L, CLIENTE, PNG)).isInstanceOf(IllegalStateException.class);
            verify(almacenamiento).eliminar("clave.webp");
        }
    }

    @Nested
    @DisplayName("Al verlo")
    class Ver {

        private ObtenerComprobanteUseCase obtener;

        @BeforeEach
        void preparar() {
            obtener = new ObtenerComprobanteUseCase(reservas, comprobantes, almacenamiento);
            when(reservas.buscar(9L)).thenReturn(Optional.of(pendiente()));
        }

        @Test
        @DisplayName("dado un comprobante, cuando lo pide el dueño o el administrador, entonces recibe la imagen (RNF-03)")
        void duenoYAdministrador() {
            when(comprobantes.buscarPorReserva(9L)).thenReturn(Optional.of(new Comprobante(1L, 9L, "clave.webp", CREADA)));
            when(almacenamiento.leer("clave.webp")).thenReturn(Optional.of(WEBP));

            assertThat(obtener.ejecutar(9L, CLIENTE, false)).isEqualTo(WEBP);
            assertThat(obtener.ejecutar(9L, 1L, true)).isEqualTo(WEBP);
        }

        @Test
        @DisplayName("dado un comprobante, cuando lo pide otro cliente, entonces no lo encuentra (RNF-03)")
        void otroCliente() {
            assertThatThrownBy(() -> obtener.ejecutar(9L, OTRO, false)).isInstanceOf(ReservaNoEncontradaException.class);
            verify(comprobantes, never()).buscarPorReserva(any());
        }

        @Test
        @DisplayName("dada una reserva sin comprobante, cuando se pide, entonces responde que no hay")
        void sinComprobante() {
            when(comprobantes.buscarPorReserva(9L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> obtener.ejecutar(9L, CLIENTE, false))
                    .isInstanceOf(ComprobanteNoEncontradoException.class);
        }
    }
}
