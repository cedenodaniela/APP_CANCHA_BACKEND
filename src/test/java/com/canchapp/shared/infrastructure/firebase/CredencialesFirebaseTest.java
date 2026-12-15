package com.canchapp.shared.infrastructure.firebase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La cuenta de servicio de Firebase llega como ruta (desarrollo) o como contenido (plataformas). */
class CredencialesFirebaseTest {

    @Test
    @DisplayName("dada la variable vacía, entonces Firebase queda sin configurar")
    void vacia() {
        assertThat(CredencialesFirebase.cargar(" ")).isEmpty();
        assertThat(CredencialesFirebase.cargar(null)).isEmpty();
    }

    @Test
    @DisplayName("dado el contenido del JSON en la variable, entonces carga la cuenta de servicio con su proyecto")
    void contenido() throws Exception {
        assertThat(CredencialesFirebase.cargar(cuentaDeServicio()).orElseThrow().getProjectId())
                .isEqualTo("canchapp-pruebas");
    }

    @Test
    @DisplayName("dada la ruta del JSON, entonces carga la misma cuenta de servicio")
    void ruta(@TempDir Path carpeta) throws Exception {
        Path archivo = Files.writeString(carpeta.resolve("cuenta.json"), cuentaDeServicio());

        assertThat(CredencialesFirebase.cargar(archivo.toString()).orElseThrow().getClientEmail())
                .isEqualTo("backend@canchapp-pruebas.iam.gserviceaccount.com");
    }

    @Test
    @DisplayName("dado un JSON que no es de una cuenta de servicio, entonces el arranque falla con un mensaje claro")
    void noEsCuentaDeServicio() {
        assertThatThrownBy(() -> CredencialesFirebase.cargar("{\"type\":\"otra-cosa\"}"))
                .isInstanceOf(RuntimeException.class);
    }

    private static String cuentaDeServicio() throws Exception {
        KeyPairGenerator generador = KeyPairGenerator.getInstance("RSA");
        generador.initialize(2048);
        String pem = "-----BEGIN PRIVATE KEY-----\\n"
                + Base64.getEncoder().encodeToString(generador.generateKeyPair().getPrivate().getEncoded())
                + "\\n-----END PRIVATE KEY-----\\n";
        return """
                {"type":"service_account","project_id":"canchapp-pruebas","private_key_id":"1",
                 "private_key":"%s","client_email":"backend@canchapp-pruebas.iam.gserviceaccount.com",
                 "client_id":"1","token_uri":"https://oauth2.googleapis.com/token"}""".formatted(pem);
    }
}
