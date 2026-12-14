package com.canchapp.usuarios.infrastructure;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * RF-22 · Un administrador desactivado pierde el acceso en su siguiente solicitud, aunque su token de
 * 24 horas siga vigente. Contra PostgreSQL con Testcontainers; sin Docker, se omite.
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
@DisplayName("RF-22 · Acceso de una cuenta desactivada")
class AccesoCuentaDesactivadaTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> BASE = new PostgreSQLContainer<>("postgres:15-alpine");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JwtEncoder emisor;
    @Autowired
    private JwtDecoder decodificador;
    @Autowired
    private JdbcTemplate jdbc;

    private Long administrador;
    private String token;

    @BeforeEach
    void preparar() {
        jdbc.update("DELETE FROM usuario WHERE email = 'desactivado@canchapp.test'");
        administrador = jdbc.queryForObject("INSERT INTO usuario (nombre, apellido, email, password, rol)"
                + " VALUES ('Luis', 'Mora', 'desactivado@canchapp.test', 'x', 'ADMINISTRADOR') RETURNING id", Long.class);
        token = token(administrador);
    }

    @Test
    @DisplayName("dado un administrador con token vigente, cuando lo desactivan, entonces su siguiente solicitud responde 401")
    void pierdeElAccesoAlDesactivarlo() throws Exception {
        mvc.perform(get("/api/v1/auth/sesion").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        jdbc.update("UPDATE usuario SET activo = FALSE WHERE id = ?", administrador);

        mvc.perform(get("/api/v1/auth/sesion").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("NO_AUTENTICADO"));
    }

    @Test
    @DisplayName("dado un administrador reactivado, entonces el mismo token vuelve a servir")
    void reactivado() throws Exception {
        jdbc.update("UPDATE usuario SET activo = FALSE WHERE id = ?", administrador);
        jdbc.update("UPDATE usuario SET activo = TRUE WHERE id = ?", administrador);

        mvc.perform(get("/api/v1/auth/sesion").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("dado un token de un usuario que no existe, entonces se rechaza, también para el tiempo real")
    void usuarioInexistente() throws Exception {
        String ajeno = token(999_999L);

        mvc.perform(get("/api/v1/auth/sesion").header("Authorization", "Bearer " + ajeno))
                .andExpect(status().isUnauthorized());
        // El tiempo real (RNF-14) usa el mismo decodificador al conectar.
        assertThatThrownBy(() -> decodificador.decode(ajeno)).isInstanceOf(JwtValidationException.class);
    }

    private String token(Long id) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(String.valueOf(id))
                .claim("rol", "ADMINISTRADOR")
                .claim("nombre", "Luis")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        return emisor.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
