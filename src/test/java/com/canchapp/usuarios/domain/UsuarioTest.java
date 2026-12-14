package com.canchapp.usuarios.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Usuario (RF-01)")
class UsuarioTest {

    private static final Instant AHORA = Instant.parse("2026-11-24T15:00:00Z");

    @Test
    @DisplayName("dado un registro público, cuando se crea la cuenta, entonces es CLIENTE, activa y con correo normalizado")
    void registroPublicoCreaCliente() {
        Usuario u = Usuario.registrarCliente(" Ana ", "Pérez", " Ana@Correo.COM ", " ", "hash", AHORA);

        assertThat(u.getRol()).isEqualTo(Rol.CLIENTE);
        assertThat(u.isActivo()).isTrue();
        assertThat(u.getEmail()).isEqualTo("ana@correo.com");
        assertThat(u.getNombre()).isEqualTo("Ana");
        assertThat(u.getTelefono()).isNull();
        assertThat(u.getHashContrasena()).isEqualTo("hash");
        assertThat(u.puedeIniciarSesion()).isTrue();
    }

    @Test
    @DisplayName("dada una contraseña de 7 caracteres, cuando se valida, entonces se rechaza")
    void contrasenaCortaSeRechaza() {
        assertThatThrownBy(() -> Usuario.validarContrasena("1234567"))
                .isInstanceOf(DatosInvalidosException.class)
                .hasMessageContaining("8 caracteres");
    }

    @Test
    @DisplayName("dada una contraseña de 8 caracteres, cuando se valida, entonces se acepta")
    void contrasenaDeOchoSeAcepta() {
        Usuario.validarContrasena("12345678");
    }

    @Test
    @DisplayName("dado un correo sin formato válido, cuando se normaliza, entonces se rechaza")
    void correoInvalidoSeRechaza() {
        assertThatThrownBy(() -> Usuario.normalizarCorreo("no-es-correo"))
                .isInstanceOf(DatosInvalidosException.class);
    }

    @Test
    @DisplayName("dado un nombre vacío, cuando se registra, entonces se rechaza")
    void nombreObligatorio() {
        assertThatThrownBy(() -> Usuario.registrarCliente(" ", "Pérez", "ana@correo.com", null, "hash", AHORA))
                .isInstanceOf(DatosInvalidosException.class)
                .hasMessageContaining("nombre");
    }

    @Test
    @DisplayName("dada una cuenta inactiva, cuando se consulta, entonces no puede iniciar sesión")
    void cuentaInactivaNoInicia() {
        Usuario u = Usuario.reconstituir(1L, "Ana", "Pérez", "ana@correo.com", null, "hash",
                Rol.CLIENTE, false, AHORA, AHORA);

        assertThat(u.puedeIniciarSesion()).isFalse();
    }

    @Test
    @DisplayName("dado un cliente, cuando edita su perfil, entonces cambian nombre, apellido y teléfono, y el correo y el rol no (RF-24)")
    void actualizarDatosNoTocaCorreoNiRol() {
        Usuario u = Usuario.registrarCliente("Ana", "Pérez", "ana@correo.com", "0991111111", "hash", AHORA);
        Instant despues = AHORA.plusSeconds(60);

        Usuario editado = u.actualizarDatos(" Ana María ", " Pérez Loor ", " 0992222222 ", despues);

        assertThat(editado.getNombre()).isEqualTo("Ana María");
        assertThat(editado.getApellido()).isEqualTo("Pérez Loor");
        assertThat(editado.getTelefono()).isEqualTo("0992222222");
        assertThat(editado.getEmail()).isEqualTo("ana@correo.com");
        assertThat(editado.getRol()).isEqualTo(Rol.CLIENTE);
        assertThat(editado.getHashContrasena()).isEqualTo("hash");
        assertThat(editado.getFechaCreacion()).isEqualTo(AHORA);
        assertThat(editado.getFechaActualizacion()).isEqualTo(despues);
    }

    @Test
    @DisplayName("dado un teléfono vacío, cuando edita su perfil, entonces queda sin teléfono (RF-24)")
    void telefonoVacioQuedaNulo() {
        Usuario u = Usuario.registrarCliente("Ana", "Pérez", "ana@correo.com", "0991111111", "hash", AHORA);

        assertThat(u.actualizarDatos("Ana", "Pérez", "  ", AHORA).getTelefono()).isNull();
    }

    @Test
    @DisplayName("dado un apellido vacío, cuando edita su perfil, entonces se rechaza como en el registro (RF-24)")
    void apellidoObligatorioAlEditar() {
        Usuario u = Usuario.registrarCliente("Ana", "Pérez", "ana@correo.com", null, "hash", AHORA);

        assertThatThrownBy(() -> u.actualizarDatos("Ana", " ", null, AHORA))
                .isInstanceOf(DatosInvalidosException.class)
                .hasMessageContaining("apellido");
    }

    @Test
    @DisplayName("dada una cuenta que nunca cambió su contraseña, entonces acepta cualquier sesión; al cambiarla, solo las emitidas desde ese segundo (RF-02, RF-24, DERCAS 0.8)")
    void cambioDeContrasenaCierraSesiones() {
        Usuario u = Usuario.registrarCliente("Ana", "Pérez", "ana@correo.com", null, "hash", AHORA);
        assertThat(u.aceptaTokenEmitidoEn(AHORA.minusSeconds(3600))).isTrue();

        Instant cambio = AHORA.plusMillis(1_500);
        Usuario cambiado = u.cambiarContrasena("hash-nuevo", cambio);

        assertThat(cambiado.getContrasenaCambiadaEn()).isEqualTo(cambio);
        assertThat(cambiado.aceptaTokenEmitidoEn(AHORA)).isFalse();
        // El iat del JWT va en segundos: el token emitido justo después del cambio sigue valiendo.
        assertThat(cambiado.aceptaTokenEmitidoEn(AHORA.plusSeconds(1))).isTrue();
        // Editar los datos o desactivarla no borra la fecha del cambio.
        assertThat(cambiado.actualizarDatos("Ana", "Pérez", null, AHORA.plusSeconds(60)).getContrasenaCambiadaEn())
                .isEqualTo(cambio);
        assertThat(cambiado.desactivar(AHORA.plusSeconds(60)).reactivar(AHORA.plusSeconds(61)).getContrasenaCambiadaEn())
                .isEqualTo(cambio);
    }
}
