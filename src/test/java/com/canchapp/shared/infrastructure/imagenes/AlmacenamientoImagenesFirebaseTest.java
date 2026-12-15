package com.canchapp.shared.infrastructure.imagenes;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Firebase Storage por su API JSON, sin salir a internet (DERCAS §2.2.2, RNF-03). */
class AlmacenamientoImagenesFirebaseTest {

    private static final String CLAVE = "0b6f3a52-8a1e-4c3f-9d2a-1f2e3d4c5b6a.webp";
    private static final String OBJETO =
            "https://storage.googleapis.com/storage/v1/b/canchapp.firebasestorage.app/o/imagenes%2F" + CLAVE;

    private MockRestServiceServer servidor;
    private AlmacenamientoImagenesFirebase almacenamiento;

    @BeforeEach
    void preparar() {
        RestClient.Builder http = RestClient.builder();
        servidor = MockRestServiceServer.bindTo(http).build();
        almacenamiento = new AlmacenamientoImagenesFirebase(() -> "token-de-acceso", "gs://canchapp.firebasestorage.app", http);
    }

    @Test
    @DisplayName("dada una imagen WebP, cuando se guarda, entonces se sube a la carpeta imagenes/ del bucket con su token")
    void guarda() {
        servidor.expect(method(HttpMethod.POST))
                .andExpect(request -> assertThat(request.getURI().toString())
                        .startsWith("https://storage.googleapis.com/upload/storage/v1/b/canchapp.firebasestorage.app/o"
                                + "?uploadType=media&name=imagenes%2F")
                        .endsWith(".webp"))
                .andExpect(header("Authorization", "Bearer token-de-acceso"))
                .andExpect(header("Content-Type", "image/webp"))
                .andExpect(content().bytes(new byte[] {1, 2, 3}))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        String clave = almacenamiento.guardar(new byte[] {1, 2, 3});

        assertThat(clave).matches("^[0-9a-f-]{36}\\.webp$");
        servidor.verify();
    }

    @Test
    @DisplayName("dada una imagen guardada, cuando se lee, entonces se descarga su contenido")
    void lee() {
        servidor.expect(requestTo(OBJETO + "?alt=media"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer token-de-acceso"))
                .andRespond(withSuccess(new byte[] {4, 5}, MediaType.parseMediaType("image/webp")));

        assertThat(almacenamiento.leer(CLAVE)).hasValue(new byte[] {4, 5});
    }

    @Test
    @DisplayName("dada una imagen que no existe en el bucket, cuando se lee, entonces no devuelve nada")
    void noExiste() {
        servidor.expect(requestTo(OBJETO + "?alt=media")).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(almacenamiento.leer(CLAVE)).isEmpty();
    }

    @Test
    @DisplayName("dada una clave que no es un UUID, cuando se lee o se borra, entonces no llama a Firebase")
    void claveInvalida() {
        assertThat(almacenamiento.leer("../../secreto")).isEmpty();
        almacenamiento.eliminar("imagenes/../otra");

        servidor.verify();
    }

    @Test
    @DisplayName("dada una imagen, cuando se borra y Firebase falla, entonces no interrumpe a quien la reemplaza")
    void borra() {
        servidor.expect(requestTo(OBJETO)).andExpect(method(HttpMethod.DELETE))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        almacenamiento.eliminar(CLAVE);

        servidor.verify();
    }
}
