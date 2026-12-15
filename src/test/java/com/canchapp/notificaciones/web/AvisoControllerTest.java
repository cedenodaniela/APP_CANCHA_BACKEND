package com.canchapp.notificaciones.web;

import com.canchapp.notificaciones.application.ConfiguracionPushWeb;
import com.canchapp.notificaciones.application.ConsultarAvisosUseCase;
import com.canchapp.notificaciones.application.ConsultarAvisosUseCase.PaginaAvisos;
import com.canchapp.notificaciones.application.RegistrarDispositivoUseCase;
import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.AvisoNoEncontradoException;
import com.canchapp.notificaciones.domain.AvisoRepository.AvisoGuardado;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.shared.infrastructure.seguridad.ConfiguracionSeguridad;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AvisoController.class)
@Import(ConfiguracionSeguridad.class)
@TestPropertySource(properties = "canchapp.seguridad.jwt-secreto=clave-de-prueba-de-al-menos-32-caracteres!!")
@DisplayName("API de avisos y dispositivos (RF-16)")
class AvisoControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ConsultarAvisosUseCase avisos;
    @MockBean
    private RegistrarDispositivoUseCase dispositivos;
    @MockBean
    private ConfiguracionPushWeb pushWeb;

    private static RequestPostProcessor cliente() {
        return jwt().jwt(j -> j.subject("7")).authorities(new SimpleGrantedAuthority("ROLE_CLIENTE"));
    }

    private static RequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("1")).authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"));
    }

    @Test
    @DisplayName("dado un administrador, cuando pide la configuración web de Firebase, entonces recibe la del ambiente (DERCAS 0.9)")
    void pushWeb() throws Exception {
        org.mockito.Mockito.when(pushWeb.activa()).thenReturn(true);
        org.mockito.Mockito.when(pushWeb.vapidKey()).thenReturn("BVapid");

        mvc.perform(get("/api/v1/avisos/push-web").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activa").value(true))
                .andExpect(jsonPath("$.vapidKey").value("BVapid"));
        mvc.perform(get("/api/v1/avisos/push-web")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("dado un cliente, cuando pide sus avisos, entonces recibe los suyos con los no leídos")
    void lista() throws Exception {
        Aviso a = new Aviso(7L, 9L, TipoAviso.PAGO_APROBADO, "Pago aprobado", "Tu reserva quedó pagada.",
                Instant.parse("2026-11-28T15:00:00Z"));
        when(avisos.listar(7L, 0, 20)).thenReturn(new PaginaAvisos(List.of(new AvisoGuardado(3L, a, false)), 0, 20, 1, 1));

        mvc.perform(get("/api/v1/avisos").with(cliente()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avisos[0].id").value(3))
                .andExpect(jsonPath("$.avisos[0].tipo").value("PAGO_APROBADO"))
                .andExpect(jsonPath("$.avisos[0].reservaId").value(9))
                .andExpect(jsonPath("$.avisos[0].leido").value(false))
                .andExpect(jsonPath("$.noLeidos").value(1));
    }

    @Test
    @DisplayName("dado un administrador, cuando pide cuántos avisos no leyó, entonces recibe los suyos")
    void noLeidosAdmin() throws Exception {
        when(avisos.noLeidos(1L)).thenReturn(4L);

        mvc.perform(get("/api/v1/avisos/no-leidos").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.noLeidos").value(4));
    }

    @Test
    @DisplayName("dado un aviso ajeno, cuando el cliente lo marca como leído, entonces responde 404")
    void marcarAjeno() throws Exception {
        doThrow(new AvisoNoEncontradoException()).when(avisos).marcarLeido(5L, 7L);

        mvc.perform(post("/api/v1/avisos/5/leido").with(cliente()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo").value("AVISO_NO_ENCONTRADO"));
    }

    @Test
    @DisplayName("dado un cliente, cuando marca todos y registra y quita su celular, entonces responde 204")
    void marcarTodosYDispositivos() throws Exception {
        mvc.perform(post("/api/v1/avisos/leidos").with(cliente())).andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/dispositivos").with(cliente())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"abc\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/dispositivos/baja").with(cliente())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"abc\"}"))
                .andExpect(status().isNoContent());

        verify(avisos).marcarTodosLeidos(7L);
        verify(dispositivos).registrar(7L, "abc");
        verify(dispositivos).eliminar(7L, "abc");
    }

    @Test
    @DisplayName("dado alguien sin sesión, cuando pide los avisos, entonces responde 401")
    void sinSesion() throws Exception {
        mvc.perform(get("/api/v1/avisos")).andExpect(status().isUnauthorized());
    }
}
