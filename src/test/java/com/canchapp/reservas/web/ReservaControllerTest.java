package com.canchapp.reservas.web;

import com.canchapp.configuracion.domain.Complejo;
import com.canchapp.configuracion.domain.TipoCuenta;
import com.canchapp.reservas.application.ConsultarReservasUseCase;
import com.canchapp.reservas.application.ConsultarReservasUseCase.ReservaDetalle;
import com.canchapp.reservas.application.ReservarCanchaUseCase;
import com.canchapp.reservas.domain.ReservaNoEncontradaException;
import com.canchapp.reservas.application.ReservarCanchaUseCase.Cotizacion;
import com.canchapp.reservas.application.ReservarCanchaUseCase.OpcionPago;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

    @MockBean
    private ConsultarReservasUseCase consultar;

    private static final Complejo COMPLEJO = new Complejo("Complejo Deportivo Calceta", "Calceta", "0969908865",
            "Banco Pichincha", TipoCuenta.AHORROS, "2201234567", "Complejo Deportivo Calceta");

    private static Reserva pendiente() {
        return Reserva.reconstituir(99L, 7L, 1L, FECHA, 1050, 1110, MetodoPago.TRANSFERENCIA, new BigDecimal("22.50"),
                EstadoReserva.PENDIENTE_COMPROBANTE, Instant.parse("2026-11-28T15:00:00Z"),
                Instant.parse("2026-11-28T15:15:00Z"), null);
    }

    private static RequestPostProcessor cliente() {
        return jwt().jwt(j -> j.subject("7")).authorities(new SimpleGrantedAuthority("ROLE_CLIENTE"));
    }

    private static RequestPostProcessor administrador() {
        return jwt().jwt(j -> j.subject("1")).authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"));
    }

    @Test
    @DisplayName("dado un cliente, cuando cotiza, entonces recibe el total, el plazo para el comprobante y los métodos de pago que puede usar (RF-10)")
    void cotiza() throws Exception {
        when(reservar.cotizar(7L, 1L, FECHA, List.of("17:30", "18:00")))
                .thenReturn(new Cotizacion(1L, "Cancha 1", FECHA, 1050, 1110, new BigDecimal("22.50"), 15, List.of(
                        new OpcionPago(MetodoPago.TRANSFERENCIA, true, null),
                        new OpcionPago(MetodoPago.EFECTIVO, false, "Ya tienes una reserva en efectivo por pagar.")),
                        new BigDecimal("10.00"), new BigDecimal("10.00")));

        mvc.perform(post("/api/v1/reservas/cotizacion").with(cliente())
                        .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancha").value("Cancha 1"))
                .andExpect(jsonPath("$.inicio").value("17:30"))
                .andExpect(jsonPath("$.fin").value("18:30"))
                .andExpect(jsonPath("$.total").value("22.50"))
                .andExpect(jsonPath("$.minutosParaComprobante").value(15))
                .andExpect(jsonPath("$.metodosPago[0].metodo").value("TRANSFERENCIA"))
                .andExpect(jsonPath("$.metodosPago[0].disponible").value(true))
                .andExpect(jsonPath("$.metodosPago[1].metodo").value("EFECTIVO"))
                .andExpect(jsonPath("$.metodosPago[1].disponible").value(false))
                .andExpect(jsonPath("$.metodosPago[1].motivo").value("Ya tienes una reserva en efectivo por pagar."));
    }

    @Test
    @DisplayName("dado un cliente, cuando reserva, entonces recibe 201 con la reserva pendiente de comprobante a su nombre")
    void reserva() throws Exception {
        Instant vence = Instant.parse("2026-11-28T15:15:00Z");
        Reserva creada = Reserva.reconstituir(99L, 7L, 1L, FECHA, 1050, 1110, MetodoPago.TRANSFERENCIA,
                new BigDecimal("22.50"), EstadoReserva.PENDIENTE_COMPROBANTE, Instant.parse("2026-11-28T15:00:00Z"),
                vence, null);
        when(reservar.reservar(eq(7L), eq(1L), eq(FECHA), any(), any(), eq(false))).thenReturn(new ReservaCreada(creada, "Cancha 1"));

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
        when(reservar.reservar(eq(7L), eq(1L), eq(FECHA), any(), any(), eq(false))).thenThrow(new HorarioOcupadoException());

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
    @DisplayName("dado el dueño, cuando consulta su reserva, entonces recibe la hora límite y los datos bancarios (RF-08)")
    void detalle() throws Exception {
        when(consultar.detalle(99L, 7L, false)).thenReturn(new ReservaDetalle(pendiente(), "Cancha 1", COMPLEJO, false, null, null));

        mvc.perform(get("/api/v1/reservas/99").with(cliente()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancha").value("Cancha 1"))
                .andExpect(jsonPath("$.estado").value("PENDIENTE_COMPROBANTE"))
                .andExpect(jsonPath("$.total").value("22.50"))
                .andExpect(jsonPath("$.venceComprobanteEn").value("2026-11-28T15:15:00Z"))
                .andExpect(jsonPath("$.datosBancarios.banco").value("Banco Pichincha"))
                .andExpect(jsonPath("$.datosBancarios.tipoCuenta").value("AHORROS"))
                .andExpect(jsonPath("$.datosBancarios.numeroCuenta").value("2201234567"))
                .andExpect(jsonPath("$.datosBancarios.titular").value("Complejo Deportivo Calceta"));
    }

    @Test
    @DisplayName("dado un administrador, cuando consulta una reserva, entonces la ve; dado otro cliente, recibe 404")
    void detalleSegunRol() throws Exception {
        when(consultar.detalle(99L, 1L, true)).thenReturn(new ReservaDetalle(pendiente(), "Cancha 1", COMPLEJO, false, null, null));
        when(consultar.detalle(99L, 7L, false)).thenThrow(new ReservaNoEncontradaException());

        mvc.perform(get("/api/v1/reservas/99").with(administrador())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/reservas/99").with(cliente()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo").value("RESERVA_NO_ENCONTRADA"));
    }

    @Test
    @DisplayName("dado un cliente con una reserva pendiente, cuando pide las reservas en curso, entonces la recibe (RF-08)")
    void enCurso() throws Exception {
        when(consultar.enCurso(7L)).thenReturn(List.of(new ReservaDetalle(pendiente(), "Cancha 1", COMPLEJO, false, null, null)));

        mvc.perform(get("/api/v1/reservas/en-curso").with(cliente()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(99));
        mvc.perform(get("/api/v1/reservas/en-curso").with(administrador())).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("dado alguien sin sesión, cuando reserva, entonces recibe 401")
    void sinSesion() throws Exception {
        mvc.perform(post("/api/v1/reservas").contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("dado un cliente, cuando pide sus próximas reservas, entonces las recibe con su estado (RF-14)")
    void misProximas() throws Exception {
        when(consultar.proximas(7L)).thenReturn(List.of(new ReservaDetalle(pendiente(), "Cancha 1", COMPLEJO, false, null, null)));

        mvc.perform(get("/api/v1/reservas/mias").param("vista", "proximas").with(cliente()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservas[0].id").value(99))
                .andExpect(jsonPath("$.reservas[0].estado").value("PENDIENTE_COMPROBANTE"))
                .andExpect(jsonPath("$.hayMas").value(false));
    }

    @Test
    @DisplayName("dado un cliente, cuando pide una página de su historial, entonces recibe la página y si hay más (RF-14)")
    void miHistorial() throws Exception {
        when(consultar.historial(7L, 2)).thenReturn(new ConsultarReservasUseCase.PaginaDetalles(
                List.of(new ReservaDetalle(pendiente(), "Cancha 1", COMPLEJO, false, null, null)), 2, true));

        mvc.perform(get("/api/v1/reservas/mias").param("vista", "historial").param("pagina", "2").with(cliente()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagina").value(2))
                .andExpect(jsonPath("$.hayMas").value(true));
    }

    @Test
    @DisplayName("dada una vista que no existe, cuando se piden mis reservas, entonces recibe 400; un administrador recibe 403")
    void vistaInvalidaYPermisos() throws Exception {
        mvc.perform(get("/api/v1/reservas/mias").param("vista", "todas").with(cliente()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("RESERVA_INVALIDA"));
        mvc.perform(get("/api/v1/reservas/mias").with(administrador())).andExpect(status().isForbidden());
    }
}
