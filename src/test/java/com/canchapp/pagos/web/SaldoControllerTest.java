package com.canchapp.pagos.web;

import com.canchapp.pagos.application.CancelarReservaUseCase;
import com.canchapp.pagos.application.CancelarReservaUseCase.Cancelacion;
import com.canchapp.pagos.application.ConsultarSaldoUseCase;
import com.canchapp.pagos.application.ConsultarSaldoUseCase.Saldo;
import com.canchapp.pagos.domain.MovimientoSaldo;
import com.canchapp.pagos.domain.TipoMovimientoSaldo;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaEnVerificacionException;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = SaldoController.class)
@Import(ConfiguracionSeguridad.class)
@TestPropertySource(properties = "canchapp.seguridad.jwt-secreto=clave-de-prueba-de-al-menos-32-caracteres!!")
@DisplayName("API de cancelación y saldo a favor (RF-12, RF-11)")
class SaldoControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockBean private CancelarReservaUseCase cancelar;
    @MockBean private ConsultarSaldoUseCase consultarSaldo;

    private static RequestPostProcessor cliente() {
        return jwt().jwt(j -> j.subject("7")).authorities(new SimpleGrantedAuthority("ROLE_CLIENTE"));
    }

    @Test
    @DisplayName("dado el dueño, cuando cancela una reserva pagada, entonces recibe la reserva cancelada y el saldo acreditado")
    void cancela() throws Exception {
        Reserva cancelada = Reserva.reconstituir(9L, 7L, 1L, LocalDate.of(2026, 11, 29), 1080, 1140, MetodoPago.TRANSFERENCIA,
                new BigDecimal("25.00"), EstadoReserva.CANCELADA, Instant.now(), null, null);
        when(cancelar.ejecutar(9L, 7L)).thenReturn(new Cancelacion(cancelada, new BigDecimal("25.00"), new BigDecimal("30.00")));

        mvc.perform(post("/api/v1/reservas/9/cancelar").with(cliente()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CANCELADA"))
                .andExpect(jsonPath("$.saldoAcreditado").value("25.00"))
                .andExpect(jsonPath("$.saldo").value("30.00"));
    }

    @Test
    @DisplayName("dada una reserva en verificación, cuando la cancela, entonces recibe 409 RESERVA_EN_VERIFICACION (RN-11)")
    void enVerificacion() throws Exception {
        when(cancelar.ejecutar(9L, 7L)).thenThrow(new ReservaEnVerificacionException());

        mvc.perform(post("/api/v1/reservas/9/cancelar").with(cliente()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("RESERVA_EN_VERIFICACION"));
    }

    @Test
    @DisplayName("dado un cliente, cuando pide su saldo, entonces recibe el saldo y sus movimientos con su signo")
    void saldo() throws Exception {
        when(consultarSaldo.ejecutar(7L)).thenReturn(new Saldo(new BigDecimal("25.00"), List.of(
                new MovimientoSaldo(1L, 7L, 9L, TipoMovimientoSaldo.CANCELACION, new BigDecimal("25.00"),
                        Instant.parse("2026-11-28T15:00:00Z")))));

        mvc.perform(get("/api/v1/saldo").with(cliente()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saldo").value("25.00"))
                .andExpect(jsonPath("$.movimientos[0].tipo").value("CANCELACION"))
                .andExpect(jsonPath("$.movimientos[0].suma").value(true))
                .andExpect(jsonPath("$.movimientos[0].monto").value("25.00"));
    }

    @Test
    @DisplayName("dado un administrador, cuando intenta cancelar o ver un saldo, entonces recibe 403")
    void administrador() throws Exception {
        RequestPostProcessor admin = jwt().jwt(j -> j.subject("1")).authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"));
        mvc.perform(post("/api/v1/reservas/9/cancelar").with(admin)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/saldo").with(admin)).andExpect(status().isForbidden());
        verifyNoInteractions(cancelar, consultarSaldo);
    }
}
