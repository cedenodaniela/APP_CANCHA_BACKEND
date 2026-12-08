package com.canchapp.usuarios.web;

import com.canchapp.shared.infrastructure.seguridad.ConfiguracionSeguridad;
import com.canchapp.usuarios.application.AdministradorResumen;
import com.canchapp.usuarios.application.CambiarEstadoAdministradorUseCase;
import com.canchapp.usuarios.application.InvitarAdministradorUseCase;
import com.canchapp.usuarios.application.ListarAdministradoresUseCase;
import com.canchapp.usuarios.application.ReenviarInvitacionUseCase;
import com.canchapp.usuarios.application.ResultadoInvitacion;
import com.canchapp.usuarios.domain.CorreoYaRegistradoException;
import com.canchapp.usuarios.domain.EstadoCuenta;
import com.canchapp.usuarios.domain.OperacionAdministradorInvalidaException;
import com.canchapp.usuarios.domain.Rol;
import com.canchapp.usuarios.domain.Usuario;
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

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdministradorController.class)
@Import(ConfiguracionSeguridad.class)
@TestPropertySource(properties = "canchapp.seguridad.jwt-secreto=clave-de-prueba-de-al-menos-32-caracteres!!")
@DisplayName("API de usuarios administradores (RF-22)")
class AdministradorControllerTest {

    private static final Instant AHORA = Instant.parse("2026-12-08T15:00:00Z");

    @Autowired
    private MockMvc mvc;

    @MockBean private ListarAdministradoresUseCase listar;
    @MockBean private InvitarAdministradorUseCase invitar;
    @MockBean private ReenviarInvitacionUseCase reenviar;
    @MockBean private CambiarEstadoAdministradorUseCase cambiarEstado;

    private static RequestPostProcessor admin(long id) {
        return jwt().jwt(j -> j.subject(String.valueOf(id)))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"));
    }

    private static Usuario cuenta(long id, String hash) {
        return Usuario.reconstituir(id, "Admin" + id, "Prueba", "admin" + id + "@correo.com", null, hash,
                Rol.ADMINISTRADOR, true, AHORA, AHORA);
    }

    @Test
    @DisplayName("dado un administrador, cuando lista, entonces recibe cada cuenta con su estado y marca la suya, sin contraseña")
    void lista() throws Exception {
        when(listar.ejecutar()).thenReturn(List.of(
                new AdministradorResumen(cuenta(1, "hash"), EstadoCuenta.ACTIVA, null, false),
                new AdministradorResumen(cuenta(2, null), EstadoCuenta.INVITADA, null, true)));

        mvc.perform(get("/api/v1/administradores").with(admin(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].estado").value("ACTIVA"))
                .andExpect(jsonPath("$[0].cuentaPropia").value(true))
                .andExpect(jsonPath("$[0].password").doesNotExist())
                .andExpect(jsonPath("$[0].hashContrasena").doesNotExist())
                .andExpect(jsonPath("$[1].estado").value("INVITADA"))
                .andExpect(jsonPath("$[1].invitacionVencida").value(true))
                .andExpect(jsonPath("$[1].cuentaPropia").value(false));
    }

    @Test
    @DisplayName("dado un correo nuevo, cuando invita, entonces recibe 201 con la cuenta y el mensaje")
    void invita() throws Exception {
        var resumen = new AdministradorResumen(cuenta(9, null), EstadoCuenta.INVITADA, AHORA.plusSeconds(1800), false);
        when(invitar.ejecutar("Luis", "Mora", "luis@correo.com"))
                .thenReturn(new ResultadoInvitacion(resumen, true, "Enviamos la invitación"));

        mvc.perform(post("/api/v1/administradores").with(admin(1)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Luis\",\"apellido\":\"Mora\",\"email\":\"luis@correo.com\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/administradores/9"))
                .andExpect(jsonPath("$.correoEnviado").value(true))
                .andExpect(jsonPath("$.mensaje").value("Enviamos la invitación"))
                .andExpect(jsonPath("$.administrador.estado").value("INVITADA"));
    }

    @Test
    @DisplayName("dado un correo ya registrado, cuando invita, entonces recibe 409 CORREO_YA_REGISTRADO")
    void correoDuplicado() throws Exception {
        when(invitar.ejecutar("Luis", "Mora", "ana@correo.com")).thenThrow(new CorreoYaRegistradoException());

        mvc.perform(post("/api/v1/administradores").with(admin(1)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Luis\",\"apellido\":\"Mora\",\"email\":\"ana@correo.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("CORREO_YA_REGISTRADO"));
    }

    @Test
    @DisplayName("dada la última cuenta activa, cuando la desactiva, entonces recibe 409 ULTIMO_ADMINISTRADOR")
    void ultimoAdministrador() throws Exception {
        when(cambiarEstado.ejecutar(1L, 2L, false)).thenThrow(OperacionAdministradorInvalidaException.ultimoAdministrador());

        mvc.perform(patch("/api/v1/administradores/2/estado").with(admin(1)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activo\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ULTIMO_ADMINISTRADOR"))
                .andExpect(jsonPath("$.mensaje").value("No se puede desactivar el último administrador activo."));
    }

    @Test
    @DisplayName("dado un cuerpo sin «activo», cuando cambia el estado, entonces recibe 400 sin tocar la cuenta")
    void faltaActivo() throws Exception {
        mvc.perform(patch("/api/v1/administradores/2/estado").with(admin(1)).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"));
        verifyNoInteractions(cambiarEstado);
    }

    @Test
    @DisplayName("dada una cuenta invitada, cuando reenvía la invitación, entonces recibe 200 con el mensaje")
    void reenvia() throws Exception {
        var resumen = new AdministradorResumen(cuenta(2, null), EstadoCuenta.INVITADA, AHORA.plusSeconds(1800), false);
        when(reenviar.ejecutar(2L)).thenReturn(new ResultadoInvitacion(resumen, true, "Enviamos la invitación"));

        mvc.perform(post("/api/v1/administradores/2/invitacion").with(admin(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.administrador.id").value(2));
    }
}
