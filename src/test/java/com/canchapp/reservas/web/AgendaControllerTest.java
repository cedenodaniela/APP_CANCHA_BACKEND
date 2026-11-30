package com.canchapp.reservas.web;

import com.canchapp.reservas.application.ConsultarAgendaUseCase;
import com.canchapp.reservas.application.ConsultarAgendaUseCase.Agenda;
import com.canchapp.reservas.application.ConsultarAgendaUseCase.CanchaDelDia;
import com.canchapp.reservas.application.ConsultarAgendaUseCase.ReservaDelDia;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.shared.infrastructure.seguridad.ConfiguracionSeguridad;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AgendaController.class)
@Import(ConfiguracionSeguridad.class)
@TestPropertySource(properties = "canchapp.seguridad.jwt-secreto=clave-de-prueba-de-al-menos-32-caracteres!!")
@DisplayName("API de la agenda del día (RF-15)")
class AgendaControllerTest {

    private static final LocalDate HOY = LocalDate.of(2026, 11, 28);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ConsultarAgendaUseCase consultar;

    @Test
    @DisplayName("dado un administrador, cuando pide la agenda de una fecha, entonces recibe las canchas con sus reservas y clientes")
    void agenda() throws Exception {
        Reserva r = Reserva.reconstituir(9L, 7L, 1L, HOY, 18 * 60, 19 * 60, MetodoPago.EFECTIVO, new BigDecimal("25.00"),
                EstadoReserva.CONFIRMADA, Instant.now(), null, null);
        when(consultar.ejecutar(HOY)).thenReturn(new Agenda(HOY, List.of(new CanchaDelDia(1L, "Cancha 1", true,
                List.of(new ReservaDelDia(r, "Ana Mera", "0991234567")), List.of()))));

        mvc.perform(get("/api/v1/agenda").param("fecha", "2026-11-28")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fecha").value("2026-11-28"))
                .andExpect(jsonPath("$.canchas[0].nombre").value("Cancha 1"))
                .andExpect(jsonPath("$.canchas[0].reservas[0].inicio").value("18:00"))
                .andExpect(jsonPath("$.canchas[0].reservas[0].estado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.canchas[0].reservas[0].metodoPago").value("EFECTIVO"))
                .andExpect(jsonPath("$.canchas[0].reservas[0].total").value("25.00"))
                .andExpect(jsonPath("$.canchas[0].reservas[0].cliente").value("Ana Mera"));
    }

    @Test
    @DisplayName("dada una fecha mal escrita, cuando se pide la agenda, entonces recibe 400")
    void fechaInvalida() throws Exception {
        mvc.perform(get("/api/v1/agenda").param("fecha", "28/11/2026")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"))))
                .andExpect(status().isBadRequest());
    }
}
