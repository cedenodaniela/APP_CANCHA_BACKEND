package com.canchapp.pagos.web;

import com.canchapp.pagos.application.ObtenerComprobanteUseCase;
import com.canchapp.pagos.application.SubirComprobanteUseCase;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaInvalidaException;
import com.canchapp.reservas.domain.ReservaNoEncontradaException;
import com.canchapp.shared.domain.ExcepcionNegocio;
import com.canchapp.shared.infrastructure.seguridad.ConfiguracionSeguridad;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ComprobanteController.class)
@Import(ConfiguracionSeguridad.class)
@TestPropertySource(properties = "canchapp.seguridad.jwt-secreto=clave-de-prueba-de-al-menos-32-caracteres!!")
@DisplayName("API del comprobante de transferencia (RF-08)")
class ComprobanteControllerTest {

    private static final MockMultipartFile FOTO = new MockMultipartFile("comprobante", "pago.png", "image/png",
            new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});

    @Autowired
    private MockMvc mvc;

    @MockBean private SubirComprobanteUseCase subir;
    @MockBean private ObtenerComprobanteUseCase obtener;

    private static RequestPostProcessor cliente() {
        return jwt().jwt(j -> j.subject("7")).authorities(new SimpleGrantedAuthority("ROLE_CLIENTE"));
    }

    private static RequestPostProcessor administrador() {
        return jwt().jwt(j -> j.subject("1")).authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"));
    }

    /** {@code multipart()} usa POST; el endpoint es PUT. */
    private static MockMultipartHttpServletRequestBuilder put(String url) {
        MockMultipartHttpServletRequestBuilder b = multipart(url);
        b.with(r -> {
            r.setMethod("PUT");
            return r;
        });
        return b;
    }

    @Test
    @DisplayName("dado el dueño de la reserva, cuando sube el comprobante, entonces la reserva queda EN_VERIFICACION")
    void subeElComprobante() throws Exception {
        Reserva enVerificacion = Reserva.reconstituir(9L, 7L, 1L, LocalDate.of(2026, 11, 29), 1080, 1140,
                MetodoPago.TRANSFERENCIA, new BigDecimal("25.00"), EstadoReserva.EN_VERIFICACION, Instant.now(), Instant.now(), null);
        when(subir.ejecutar(eq(9L), eq(7L), any())).thenReturn(enVerificacion);

        mvc.perform(put("/api/v1/reservas/9/comprobante").file(FOTO).with(cliente()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservaId").value(9))
                .andExpect(jsonPath("$.estado").value("EN_VERIFICACION"));
    }

    @Test
    @DisplayName("dado que pasó el plazo, cuando sube el comprobante, entonces recibe 409 PLAZO_VENCIDO (RN-05)")
    void plazoVencido() throws Exception {
        when(subir.ejecutar(eq(9L), eq(7L), any())).thenThrow(new ReservaInvalidaException("PLAZO_VENCIDO",
                "El tiempo para subir el comprobante terminó y el horario se liberó. Elige otro horario.",
                ExcepcionNegocio.Tipo.CONFLICTO));

        mvc.perform(put("/api/v1/reservas/9/comprobante").file(FOTO).with(cliente()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("PLAZO_VENCIDO"));
    }

    @Test
    @DisplayName("dado un administrador, cuando intenta subir un comprobante, entonces recibe 403")
    void administradorNoSube() throws Exception {
        mvc.perform(put("/api/v1/reservas/9/comprobante").file(FOTO).with(administrador()))
                .andExpect(status().isForbidden());
        verifyNoInteractions(subir);
    }

    @Test
    @DisplayName("dado el dueño o el administrador, cuando pide el comprobante, entonces recibe la imagen WebP sin caché compartida (RNF-03)")
    void veLaImagen() throws Exception {
        when(obtener.ejecutar(9L, 7L, false)).thenReturn(new byte[]{1, 2, 3});
        when(obtener.ejecutar(9L, 1L, true)).thenReturn(new byte[]{1, 2, 3});

        mvc.perform(get("/api/v1/reservas/9/comprobante").with(cliente()))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/webp"))
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(get("/api/v1/reservas/9/comprobante").with(administrador()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("dado otro cliente, cuando pide el comprobante, entonces recibe 404")
    void otroCliente() throws Exception {
        when(obtener.ejecutar(9L, 7L, false)).thenThrow(new ReservaNoEncontradaException());

        mvc.perform(get("/api/v1/reservas/9/comprobante").with(cliente()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo").value("RESERVA_NO_ENCONTRADA"));
    }

    @Test
    @DisplayName("dado alguien sin sesión, cuando pide el comprobante, entonces recibe 401")
    void sinSesion() throws Exception {
        mvc.perform(get("/api/v1/reservas/9/comprobante")).andExpect(status().isUnauthorized());
    }
}
