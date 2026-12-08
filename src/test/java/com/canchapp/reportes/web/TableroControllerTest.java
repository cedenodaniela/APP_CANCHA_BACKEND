package com.canchapp.reportes.web;

import com.canchapp.reportes.application.ConsultarTableroUseCase;
import com.canchapp.reportes.application.ConsultarTableroUseCase.Cobrado;
import com.canchapp.reportes.application.ConsultarTableroUseCase.Tablero;
import com.canchapp.reportes.application.GenerarReporteUseCase.Ocupacion;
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
import java.time.LocalDate;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = TableroController.class)
@Import(ConfiguracionSeguridad.class)
@TestPropertySource(properties = "canchapp.seguridad.jwt-secreto=clave-de-prueba-de-al-menos-32-caracteres!!")
@DisplayName("API del tablero (RF-19)")
class TableroControllerTest {

    private static final LocalDate HOY = LocalDate.of(2026, 11, 28);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ConsultarTableroUseCase consultar;

    @Test
    @DisplayName("dado un administrador, cuando pide el tablero de una fecha, entonces recibe los cuatro indicadores ya calculados")
    void tablero() throws Exception {
        when(consultar.ejecutar(HOY)).thenReturn(new Tablero(HOY, 5,
                new Ocupacion(new BigDecimal("28.00"), new BigDecimal("7.00"), new BigDecimal("25.0")), 2,
                new Cobrado(new BigDecimal("40.00"), new BigDecimal("25.00"), new BigDecimal("65.00"))));

        mvc.perform(get("/api/v1/tablero").param("fecha", "2026-11-28")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fecha").value("2026-11-28"))
                .andExpect(jsonPath("$.reservasDelDia").value(5))
                .andExpect(jsonPath("$.ocupacion.porcentaje").value("25.0"))
                .andExpect(jsonPath("$.comprobantesPorVerificar").value(2))
                .andExpect(jsonPath("$.cobrado.total").value("65.00"));
    }

    @Test
    @DisplayName("dada una fecha mal escrita, cuando pide el tablero, entonces recibe 400")
    void fechaInvalida() throws Exception {
        mvc.perform(get("/api/v1/tablero").param("fecha", "28/11/2026")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"))))
                .andExpect(status().isBadRequest());
    }
}
