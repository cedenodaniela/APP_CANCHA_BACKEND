package com.canchapp.reportes.web;

import com.canchapp.reportes.application.GenerarReporteUseCase;
import com.canchapp.reportes.application.GenerarReporteUseCase.ClienteInasistente;
import com.canchapp.reportes.application.GenerarReporteUseCase.Conteos;
import com.canchapp.reportes.application.GenerarReporteUseCase.Dia;
import com.canchapp.reportes.application.GenerarReporteUseCase.Ingresos;
import com.canchapp.reportes.application.GenerarReporteUseCase.Ocupacion;
import com.canchapp.reportes.application.GenerarReporteUseCase.OcupacionCancha;
import com.canchapp.reportes.application.GenerarReporteUseCase.OcupacionFranja;
import com.canchapp.reportes.application.GenerarReporteUseCase.Reporte;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ReporteController.class)
@Import(ConfiguracionSeguridad.class)
@TestPropertySource(properties = "canchapp.seguridad.jwt-secreto=clave-de-prueba-de-al-menos-32-caracteres!!")
@DisplayName("API de reportes (RF-17, RF-23)")
class ReporteControllerTest {

    private static final LocalDate HOY = LocalDate.of(2026, 11, 28);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private GenerarReporteUseCase generar;

    @Test
    @DisplayName("dado un administrador, cuando pide el reporte de un rango, entonces recibe ocupación, ingresos y conteos")
    void reporte() throws Exception {
        Ocupacion o = new Ocupacion(new BigDecimal("28.0"), new BigDecimal("5.0"), new BigDecimal("17.9"));
        when(generar.ejecutar(HOY.minusDays(6), HOY)).thenReturn(new Reporte(HOY.minusDays(6), HOY, o,
                List.of(new OcupacionCancha(1L, "Cancha 1", o, List.of(new OcupacionFranja("10:00", "18:00", o)))),
                List.of(new OcupacionFranja("10:00", "18:00", o)),
                new Ingresos(new BigDecimal("30.00"), new BigDecimal("20.00"), new BigDecimal("50.00"), new BigDecimal("10.00")),
                new Conteos(2, 1, new BigDecimal("25.00"), 1, 0, 1),
                List.of(new Dia(HOY, new BigDecimal("5.0"), new BigDecimal("50.00"))),
                List.of(new ClienteInasistente(7L, "Ana Mera", "0991234567", 1))));

        mvc.perform(get("/api/v1/reportes").param("desde", "2026-11-22").param("hasta", "2026-11-28")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ocupacion.porcentaje").value("17.9"))
                .andExpect(jsonPath("$.porCancha[0].nombre").value("Cancha 1"))
                .andExpect(jsonPath("$.ingresos.cobrado").value("50.00"))
                .andExpect(jsonPath("$.ingresos.saldoAplicado").value("10.00"))
                .andExpect(jsonPath("$.reservas.inasistencias").value(1))
                .andExpect(jsonPath("$.porDia[0].fecha").value("2026-11-28"))
                .andExpect(jsonPath("$.porFranja[0].inicio").value("10:00"))
                .andExpect(jsonPath("$.porCancha[0].porFranja[0].ocupacion.porcentaje").value("17.9"))
                .andExpect(jsonPath("$.inasistentes[0].nombre").value("Ana Mera"));
    }

    private static Reporte reporteDeUnDia() {
        Ocupacion o = new Ocupacion(new BigDecimal("28.0"), new BigDecimal("5.0"), new BigDecimal("17.9"));
        return new Reporte(HOY, HOY, o, List.of(), List.of(),
                new Ingresos(new BigDecimal("30.00"), new BigDecimal("20.00"), new BigDecimal("50.00"), new BigDecimal("10.00")),
                new Conteos(2, 1, new BigDecimal("25.00"), 1, 0, 1),
                List.of(new Dia(HOY, new BigDecimal("5.0"), new BigDecimal("50.00"))),
                List.of(new ClienteInasistente(7L, "Ana Mera", "0991234567", 1)));
    }

    @Test
    @DisplayName("dado un administrador, cuando exporta el reporte, entonces recibe el CSV del mismo rango como archivo adjunto")
    void exportaCsv() throws Exception {
        when(generar.ejecutar(HOY, HOY)).thenReturn(reporteDeUnDia());

        byte[] cuerpo = mvc.perform(get("/api/v1/reportes/csv").param("desde", "2026-11-28").param("hasta", "2026-11-28")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"))))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"reporte-canchapp-2026-11-28-a-2026-11-28.csv\""))
                .andReturn().getResponse().getContentAsByteArray();

        String csv = new String(cuerpo, java.nio.charset.StandardCharsets.UTF_8);
        assertThat(csv).startsWith(ReporteCsv.BOM).contains("Cobrado (transferencias + efectivo);50,00", "Ana Mera;0991234567;1");
    }

    @Test
    @DisplayName("dada una fecha mal escrita, cuando exporta, entonces recibe 400 con el mensaje en JSON")
    void exportaConFechaInvalida() throws Exception {
        mvc.perform(get("/api/v1/reportes/csv").param("desde", "28/11/2026")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("La fecha debe tener el formato AAAA-MM-DD."));
    }
}
