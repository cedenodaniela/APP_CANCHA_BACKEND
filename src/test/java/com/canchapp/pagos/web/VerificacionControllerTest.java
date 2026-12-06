package com.canchapp.pagos.web;

import com.canchapp.pagos.domain.RevisionesComprobante;
import com.canchapp.pagos.application.ConsultarHistorialComprobantesUseCase;
import com.canchapp.pagos.application.ListarComprobantesPendientesUseCase;
import com.canchapp.pagos.application.ListarComprobantesPendientesUseCase.ComprobantePendiente;
import com.canchapp.pagos.application.VerificarComprobanteUseCase;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaModificadaException;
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

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = VerificacionController.class)
@Import(ConfiguracionSeguridad.class)
@TestPropertySource(properties = "canchapp.seguridad.jwt-secreto=clave-de-prueba-de-al-menos-32-caracteres!!")
@DisplayName("API de verificación de comprobantes (RF-09)")
class VerificacionControllerTest {

    private static final LocalDate DOMINGO = LocalDate.of(2026, 11, 29);

    @Autowired
    private MockMvc mvc;

    @MockBean private ListarComprobantesPendientesUseCase listar;
    @MockBean private VerificarComprobanteUseCase verificar;
    @MockBean private ConsultarHistorialComprobantesUseCase historial;

    private static RequestPostProcessor administrador() {
        return jwt().jwt(j -> j.subject("1")).authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"));
    }

    private static Reserva con(EstadoReserva estado) {
        return Reserva.reconstituir(9L, 7L, 1L, DOMINGO, 1080, 1140, MetodoPago.TRANSFERENCIA, new BigDecimal("25.00"),
                estado, Instant.now(), Instant.now(), null);
    }

    @Test
    @DisplayName("dado un administrador, cuando pide los pendientes, entonces recibe el cliente, el horario y el monto esperado")
    void pendientes() throws Exception {
        when(listar.ejecutar()).thenReturn(List.of(new ComprobantePendiente(9L, "Ana Mera", "0991234567", 1L, "Cancha 1",
                DOMINGO, 1080, 1140, new BigDecimal("25.00"), Instant.parse("2026-11-28T15:10:00Z"), true, new BigDecimal("25.00"))));

        mvc.perform(get("/api/v1/comprobantes/pendientes").with(administrador()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].reservaId").value(9))
                .andExpect(jsonPath("$[0].cliente").value("Ana Mera"))
                .andExpect(jsonPath("$[0].inicio").value("18:00"))
                .andExpect(jsonPath("$[0].fin").value("19:00"))
                .andExpect(jsonPath("$[0].total").value("25.00"))
                .andExpect(jsonPath("$[0].subidoEn").value("2026-11-28T15:10:00Z"))
                .andExpect(jsonPath("$[0].cancelacionSolicitada").value(true));
    }

    @Test
    @DisplayName("dado un administrador, cuando aprueba, entonces la reserva queda PAGADA")
    void aprueba() throws Exception {
        when(verificar.aprobar(9L, 1L)).thenReturn(con(EstadoReserva.PAGADA));

        mvc.perform(post("/api/v1/reservas/9/aprobar").with(administrador()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PAGADA"));
    }

    @Test
    @DisplayName("dado un administrador, cuando rechaza con motivo, entonces la reserva queda RECHAZADA")
    void rechaza() throws Exception {
        when(verificar.rechazar(9L, "El monto no coincide", 1L)).thenReturn(con(EstadoReserva.RECHAZADA));

        mvc.perform(post("/api/v1/reservas/9/rechazar").with(administrador())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motivo\": \"El monto no coincide\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("RECHAZADA"));
    }

    @Test
    @DisplayName("dado un rechazo sin motivo, cuando se envía, entonces recibe 400 (RN-06)")
    void rechazoSinMotivo() throws Exception {
        when(verificar.rechazar(9L, null, 1L)).thenThrow(ReservaInvalidaException.datos("Escribe el motivo del rechazo."));

        mvc.perform(post("/api/v1/reservas/9/rechazar").with(administrador())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("Escribe el motivo del rechazo."));
    }

    @Test
    @DisplayName("dado que otro administrador ya la revisó, cuando aprueba, entonces recibe 409 RESERVA_MODIFICADA")
    void otroAdministrador() throws Exception {
        when(verificar.aprobar(9L, 1L)).thenThrow(new ReservaModificadaException());

        mvc.perform(post("/api/v1/reservas/9/aprobar").with(administrador()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("RESERVA_MODIFICADA"));
    }

    @Test
    @DisplayName("dado un administrador, cuando pide el historial de rechazados, entonces recibe el resultado, quién lo revisó y el motivo (RF-09)")
    void historial() throws Exception {
        when(historial.ejecutar(RevisionesComprobante.Filtro.RECHAZADOS, 0, 20)).thenReturn(new RevisionesComprobante.Pagina(
                List.of(new RevisionesComprobante.ComprobanteRevisado(9L, "Ana Mera", "0991234567", "Cancha 1", DOMINGO,
                        1080, 1140, new BigDecimal("25.00"), new BigDecimal("25.00"), EstadoReserva.RECHAZADA,
                        Instant.parse("2026-11-28T15:10:00Z"), RevisionesComprobante.Resultado.RECHAZADO,
                        Instant.parse("2026-11-28T15:20:00Z"), "Daniela Cedeño", "El monto no coincide")),
                0, 20, 1));

        mvc.perform(get("/api/v1/comprobantes").param("estado", "RECHAZADOS").with(administrador()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.comprobantes[0].resultado").value("RECHAZADO"))
                .andExpect(jsonPath("$.comprobantes[0].revisadoPor").value("Daniela Cedeño"))
                .andExpect(jsonPath("$.comprobantes[0].inicio").value("18:00"))
                .andExpect(jsonPath("$.comprobantes[0].motivoRechazo").value("El monto no coincide"));
    }
}
