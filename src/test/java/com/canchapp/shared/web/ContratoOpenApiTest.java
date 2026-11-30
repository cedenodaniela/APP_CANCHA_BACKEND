package com.canchapp.shared.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrato de la API (AGENTS.md §4 y §12): el {@code openapi.json} que publica springdoc es el que
 * validan APP_CANCHA_MOVIL y APP_CANCHA_WEB.
 * <p>
 * Esta prueba lo genera en {@code target/openapi.json} (el CI lo publica como artefacto) y lo compara
 * con el versionado en {@code contrato/openapi.json}. Si un cambio de endpoints o DTOs no actualizó el
 * contrato, falla: así cada cambio de la API se ve en el diff del Pull Request.
 * <p>
 * Para actualizarlo: {@code ./mvnw test -Dtest=ContratoOpenApiTest -Dcontrato.actualizar=true}.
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
        "canchapp.tareas.activas=false",
        "springdoc.api-docs.enabled=true"
})
@DisplayName("Contrato de la API (openapi.json)")
class ContratoOpenApiTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> BASE = new PostgreSQLContainer<>("postgres:15-alpine");

    private static final Path GENERADO = Path.of("target", "openapi.json");
    private static final Path VERSIONADO = Path.of("contrato", "openapi.json");

    /** Ordena las claves para que el archivo no cambie entre ejecuciones si la API no cambió. */
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);

    @Autowired
    private MockMvc mvc;

    @Test
    @DisplayName("dado el código actual, cuando se genera el openapi.json, entonces coincide con contrato/openapi.json")
    void contratoAlDia() throws Exception {
        String crudo = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        // Jackson indenta con el fin de línea del sistema (CRLF en Windows): se fija LF para que el
        // archivo sea el mismo en cualquier máquina y en el CI.
        String generado = JSON.writeValueAsString(JSON.readValue(crudo, Object.class)).replace("\r\n", "\n") + "\n";

        Files.createDirectories(GENERADO.getParent());
        Files.writeString(GENERADO, generado, StandardCharsets.UTF_8);

        if (Boolean.getBoolean("contrato.actualizar") || "true".equals(System.getenv("CONTRATO_ACTUALIZAR"))) {
            Files.createDirectories(VERSIONADO.getParent());
            Files.writeString(VERSIONADO, generado, StandardCharsets.UTF_8);
        }

        assertThat(Files.exists(VERSIONADO))
                .as("Falta contrato/openapi.json. Genéralo con: ./mvnw test -Dtest=ContratoOpenApiTest -Dcontrato.actualizar=true")
                .isTrue();
        // Se comparan sin importar el fin de línea: Git puede guardar el archivo con CRLF en Windows.
        String versionado = Files.readString(VERSIONADO, StandardCharsets.UTF_8).replace("\r\n", "\n");
        assertThat(generado)
                .as("El contrato de la API cambió y contrato/openapi.json no está al día. Revisa el cambio y "
                        + "actualízalo con: ./mvnw test -Dtest=ContratoOpenApiTest -Dcontrato.actualizar=true")
                .isEqualTo(versionado);
    }
}
