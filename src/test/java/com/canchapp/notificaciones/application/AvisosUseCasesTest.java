package com.canchapp.notificaciones.application;

import com.canchapp.notificaciones.domain.AvisoNoEncontradoException;
import com.canchapp.notificaciones.domain.AvisoRepository;
import com.canchapp.notificaciones.domain.DispositivoRepository;
import com.canchapp.notificaciones.domain.NotificacionInvalidaException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Notificaciones · avisos y dispositivos (RF-16)")
class AvisosUseCasesTest {

    private static final Instant AHORA = Instant.parse("2026-11-28T15:00:00Z");

    private AvisoRepository avisos;
    private DispositivoRepository dispositivos;
    private ConsultarAvisosUseCase consultar;
    private RegistrarDispositivoUseCase registrar;

    @BeforeEach
    void preparar() {
        avisos = mock(AvisoRepository.class);
        dispositivos = mock(DispositivoRepository.class);
        consultar = new ConsultarAvisosUseCase(avisos);
        registrar = new RegistrarDispositivoUseCase(dispositivos, Clock.fixed(AHORA, ZoneId.of("America/Guayaquil")));
    }

    @Test
    @DisplayName("dado un usuario, cuando lista sus avisos, entonces recibe la página con el total y los no leídos")
    void lista() {
        when(avisos.delUsuario(7L, 1, 20)).thenReturn(List.of());
        when(avisos.contarDelUsuario(7L)).thenReturn(25L);
        when(avisos.contarNoLeidos(7L)).thenReturn(3L);

        ConsultarAvisosUseCase.PaginaAvisos p = consultar.listar(7L, 1, 20);

        assertThat(p.total()).isEqualTo(25);
        assertThat(p.noLeidos()).isEqualTo(3);
    }

    @Test
    @DisplayName("dada una página negativa o un tamaño fuera de 1 a 50, cuando lista, entonces se rechaza sin consultar")
    void paginaInvalida() {
        assertThatThrownBy(() -> consultar.listar(7L, -1, 20)).isInstanceOf(NotificacionInvalidaException.class);
        assertThatThrownBy(() -> consultar.listar(7L, 0, 0)).isInstanceOf(NotificacionInvalidaException.class);
        assertThatThrownBy(() -> consultar.listar(7L, 0, 51)).isInstanceOf(NotificacionInvalidaException.class);
        verifyNoInteractions(avisos);
    }

    @Test
    @DisplayName("dado un aviso de otro usuario, cuando lo marca como leído, entonces no lo encuentra")
    void marcarAjeno() {
        when(avisos.marcarLeido(5L, 7L)).thenReturn(false);

        assertThatThrownBy(() -> consultar.marcarLeido(5L, 7L)).isInstanceOf(AvisoNoEncontradoException.class);
    }

    @Test
    @DisplayName("dado un token con espacios, cuando se registra, entonces se guarda limpio con la hora actual")
    void registraToken() {
        registrar.registrar(7L, "  abc123  ");

        verify(dispositivos).registrar(7L, "abc123", AHORA);
    }

    @Test
    @DisplayName("dado un token vacío o demasiado largo, cuando se registra o se quita, entonces se rechaza")
    void tokenInvalido() {
        assertThatThrownBy(() -> registrar.registrar(7L, " ")).isInstanceOf(NotificacionInvalidaException.class);
        assertThatThrownBy(() -> registrar.registrar(7L, null)).isInstanceOf(NotificacionInvalidaException.class);
        assertThatThrownBy(() -> registrar.eliminar(7L, "x".repeat(513))).isInstanceOf(NotificacionInvalidaException.class);
        verifyNoInteractions(dispositivos);
    }
}
