package com.canchapp.usuarios.web;

import com.canchapp.usuarios.domain.CodificadorContrasena;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * RF-24 · «Mi perfil»: autorización, que el correo y el rol no cambian y el cambio de contraseña
 * completo, contra PostgreSQL con Testcontainers. Sin Docker, se omite.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "canchapp.seguridad.jwt-secreto=clave-de-prueba-de-al-menos-32-caracteres!!",
        "spring.datasource.username=canchapp",
        "spring.datasource.password=canchapp",
        "canchapp.admin-inicial.email=",
        "canchapp.admin-inicial.contrasena=",
        "canchapp.tareas.activas=false"
})
@DisplayName("RF-24 · Mi perfil")
class PerfilControllerTest {

    private static final String RUTA = "/api/v1/usuarios/me";
    private static final String CORREO = "perfil.cliente@canchapp.test";

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> BASE = new PostgreSQLContainer<>("postgres:15-alpine");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JwtEncoder emisor;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private CodificadorContrasena codificador;

    private String cliente;
    private String administrador;

    @BeforeEach
    void preparar() {
        jdbc.update("DELETE FROM usuario WHERE email LIKE 'perfil.%'");
        Long idCliente = jdbc.queryForObject("INSERT INTO usuario (nombre, apellido, email, telefono, password, rol)"
                + " VALUES ('Ana', 'Pérez', ?, '0991111111', ?, 'CLIENTE') RETURNING id", Long.class,
                CORREO, codificador.codificar("actual-123"));
        Long idAdmin = jdbc.queryForObject("INSERT INTO usuario (nombre, apellido, email, password, rol)"
                + " VALUES ('Luis', 'Mora', 'perfil.admin@canchapp.test', 'x', 'ADMINISTRADOR') RETURNING id", Long.class);
        cliente = "Bearer " + token(idCliente, "CLIENTE");
        administrador = "Bearer " + token(idAdmin, "ADMINISTRADOR");
    }

    @Test
    @DisplayName("dado que no hay sesión, cuando se pide el perfil, entonces responde 401")
    void sinSesion() throws Exception {
        mvc.perform(get(RUTA)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("NO_AUTENTICADO"));
    }

    @Test
    @DisplayName("dado un cliente, cuando pide su perfil, entonces ve sus datos, su saldo y su pago en efectivo, sin la contraseña")
    void perfilDelCliente() throws Exception {
        mvc.perform(get(RUTA).header("Authorization", cliente))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(CORREO))
                .andExpect(jsonPath("$.nombre").value("Ana"))
                .andExpect(jsonPath("$.rol").value("CLIENTE"))
                .andExpect(jsonPath("$.cuentaCreadaEl").isNotEmpty())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.cliente.saldoFavor").isString())
                .andExpect(jsonPath("$.cliente.inasistencias").value(0))
                .andExpect(jsonPath("$.cliente.pagoEfectivo.permitido").value(true));
    }

    @Test
    @DisplayName("dado un administrador, cuando pide su perfil, entonces no recibe saldo ni pago en efectivo")
    void perfilDelAdministrador() throws Exception {
        mvc.perform(get(RUTA).header("Authorization", administrador))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rol").value("ADMINISTRADOR"))
                .andExpect(jsonPath("$.cliente").value(nullValue()));
    }

    @Test
    @DisplayName("dado un cliente, cuando edita su perfil y manda otro correo y rol, entonces cambian sus datos y el correo y el rol no")
    void editarNoCambiaCorreoNiRol() throws Exception {
        mvc.perform(patch(RUTA).header("Authorization", cliente).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre":"Ana María","apellido":"Pérez Loor","telefono":"0992222222",
                                 "email":"otro@canchapp.test","rol":"ADMINISTRADOR"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Ana María"))
                .andExpect(jsonPath("$.telefono").value("0992222222"))
                .andExpect(jsonPath("$.email").value(CORREO))
                .andExpect(jsonPath("$.rol").value("CLIENTE"));
    }

    @Test
    @DisplayName("dado un apellido vacío, cuando edita su perfil, entonces responde 400 DATOS_INVALIDOS")
    void editarSinApellido() throws Exception {
        mvc.perform(patch(RUTA).header("Authorization", cliente).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Ana\",\"apellido\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"));
    }

    @Test
    @DisplayName("dada la contraseña actual incorrecta, cuando la cambia, entonces responde 400 sin cerrar la sesión")
    void contrasenaActualIncorrecta() throws Exception {
        mvc.perform(put(RUTA + "/contrasena").header("Authorization", cliente).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actual\":\"otra-cosa\",\"nueva\":\"nueva-1234\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("CONTRASENA_ACTUAL_INCORRECTA"));
        login("actual-123").andExpect(status().isOk());
    }

    @Test
    @DisplayName("dada la contraseña actual correcta, cuando la cambia, entonces entra con la nueva y no con la anterior, y las otras sesiones se cierran (DERCAS 0.8)")
    void cambiaLaContrasena() throws Exception {
        String respuesta = mvc.perform(put(RUTA + "/contrasena").header("Authorization", cliente)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actual\":\"actual-123\",\"nueva\":\"nueva-1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.expiraEn").isNotEmpty())
                .andExpect(jsonPath("$.usuario.rol").value("CLIENTE"))
                .andReturn().getResponse().getContentAsString();
        String nuevo = "Bearer " + com.jayway.jsonpath.JsonPath.read(respuesta, "$.token");

        // La sesión con la que se cambió (y cualquier otra anterior) ya no vale; la del token nuevo sí.
        mvc.perform(get(RUTA).header("Authorization", cliente)).andExpect(status().isUnauthorized());
        mvc.perform(get(RUTA).header("Authorization", nuevo)).andExpect(status().isOk());
        login("nueva-1234").andExpect(status().isOk());
        login("actual-123").andExpect(status().isUnauthorized());
    }

    private org.springframework.test.web.servlet.ResultActions login(String contrasena) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + CORREO + "\",\"password\":\"" + contrasena + "\"}"));
    }

    private String token(Long id, String rol) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(String.valueOf(id))
                .claim("rol", rol)
                .claim("nombre", "Prueba")
                // Emitido unos segundos antes, como una sesión abierta de verdad: el cambio de contraseña la cierra.
                .issuedAt(Instant.now().minusSeconds(5))
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        return emisor.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
