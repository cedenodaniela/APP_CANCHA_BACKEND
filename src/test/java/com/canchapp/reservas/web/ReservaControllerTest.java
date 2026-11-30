package com.canchapp.reservas.web;

import com.canchapp.reservas.application.ReservarCanchaUseCase;
import com.canchapp.reservas.application.ReservarCanchaUseCase.Cotizacion;
import com.canchapp.reservas.application.ReservarCanchaUseCase.ReservaCreada;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.HorarioOcupadoException;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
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

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ReservaController.class)
@Import(ConfiguracionSeguridad.class)
@TestPropertySource(properties = "canchapp.seguridad.jwt-secreto=clave-de-prueba-de-al-menos-32-caracteres!!")
@DisplayName("API de reservas (RF-07)")
class ReservaControllerTest {

    private static final LocalDate FECHA = LocalDate.of(2026, 11, 28);
    private static final String CUERPO = """
            {"canchaId": 1, "fecha": "2026-11-28", "bloques": ["17:30", "18:00"]}""";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ReservarCanchaUseCase reservar;

    private static RequestPostProcessor cliente() {
        return jwt().jwt(j -> j.subject("7")).authorities(new SimpleGrantedAuthority("ROLE_CLIENTE"));
    }

    private static RequestPostProcessor administrador() {
        return jwt().jwt(j -> j.subject("1")).authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"));
    }

    @Test
    @DisplayName("dado un cliente, cuando cotiza, entonces recibe el total que calcula el backend y el plazo para el comprobante")
    void cotiza() throws Exception {
        when(reservar.cotizar(1L, FECHA, List.of("17:30", "18:00")))
                .thenReturn(new Cotizacion(1L, "Cancha 1", FECHA, 1050, 1110, new BigDecimal("22.50"), 15));

        mvc.perform(post("/api/v1/reservas/cotizacion").with(cliente())
                        .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancha").value("Cancha 1"))
                .andExpect(jsonPath("$.inicio").value("17:30"))
                .andExpect(jsonPath("$.fin").value("18:30"))
                .andExpect(jsonPath("$.metodoPago").value("TRANSFERENCIA"))
                .andExpect(jsonPath("$.total").value("22.50"))
                .andExpect(jsonPath("$.minutosParaComprobante").value(15));
    }

    @Test
    @DisplayName("dado un cliente, cuando reserva, entonces recibe 201 con la reserva pendiente de comprobante a su nombre")
    void reserva() throws Exception {
        Instant vence = Instant.parse("2026-11-28T15:15:00Z");
        Reserva creada = Reserva.reconstituir(99L, 7L, 1L, FECHA, 1050, 1110, MetodoPago.TRANSFERENCIA,
                new BigDecimal("22.50"), EstadoReserva.PENDIENTE_COMPROBANTE, Instant.parse("2026-11-28T15:00:00Z"),
                vence, null);
        when(reservar.reservar(eq(7L), eq(1L), eq(FECHA), any())).thenReturn(new ReservaCreada(creada, "Cancha 1"));

        mvc.perform(post("/api/v1/reservas").with(cliente()).contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(99))
                .andExpect(jsonPath("$.estado").value("PENDIENTE_COMPROBANTE"))
                .andExpect(jsonPath("$.total").value("22.50"))
                .andExpect(jsonPath("$.inicio").value("17:30"))
                .andExpect(jsonPath("$.fin").value("18:30"))
                .andExpect(jsonPath("$.venceComprobanteEn").value("2026-11-28T15:15:00Z"));
    }

    @Test
    @DisplayName("dado un horario que otro cliente acaba de tomar, cuando reserva, entonces recibe 409 HORARIO_OCUPADO (RN-04)")
    void horarioOcupado() throws Exception {
        when(reservar.reservar(eq(7L), eq(1L), eq(FECHA), any())).thenThrow(new HorarioOcupadoException());

        mvc.perform(post("/api/v1/reservas").with(cliente()).contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("HORARIO_OCUPADO"))
                .andExpect(jsonPath("$.mensaje").value("Este horario ya fue reservado. Elige otro."));
    }

    @Test
    @DisplayName("dada una fecha mal escrita, cuando reserva, entonces recibe 400")
    void fechaInvalida() throws Exception {
        mvc.perform(post("/api/v1/reservas").with(cliente()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"canchaId\": 1, \"fecha\": \"28/11/2026\", \"bloques\": [\"17:30\", \"18:00\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("RESERVA_INVALIDA"));
    }

    @Test
    @DisplayName("dado un administrador, cuando intenta reservar o cotizar, entonces recibe 403: solo reserva el cliente")
    void administradorNoReserva() throws Exception {
        mvc.perform(post("/api/v1/reservas").with(administrador()).contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/reservas/cotizacion").with(administrador()).contentType(MediaType.APPLICATION_JSON)
                        .content(CUERPO))
                .andExpect(status().isForbidden());
        verifyNoInteractions(reservar);
    }

    @Test
    @DisplayName("dado alguien sin sesión, cuando reserva, entonces recibe 401")
    void sinSesion() throws Exception {
        mvc.perform(post("/api/v1/reservas").contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                .andExpect(status().isUnauthorized());
    }
}
