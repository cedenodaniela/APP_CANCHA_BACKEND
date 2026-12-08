package com.canchapp.usuarios.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Cuentas de administrador (RF-22)")
class AdministradorInvitadoTest {

    private static final Instant AHORA = Instant.parse("2026-12-08T15:00:00Z");
    private static final Instant DESPUES = AHORA.plusSeconds(60);

    @Test
    @DisplayName("dado un administrador invitado, cuando se crea, entonces es ADMINISTRADOR, sin contraseña, INVITADA y no puede iniciar sesión")
    void invitadoSinContrasena() {
        Usuario u = Usuario.invitarAdministrador(" Luis ", "Mora", " Luis@Correo.COM ", AHORA);

        assertThat(u.getRol()).isEqualTo(Rol.ADMINISTRADOR);
        assertThat(u.getEmail()).isEqualTo("luis@correo.com");
        assertThat(u.getHashContrasena()).isNull();
        assertThat(u.estadoCuenta()).isEqualTo(EstadoCuenta.INVITADA);
        assertThat(u.puedeIniciarSesion()).isFalse();
    }

    @Test
    @DisplayName("dado un invitado, cuando crea su contraseña, entonces queda ACTIVA y puede iniciar sesión")
    void creaSuContrasena() {
        Usuario u = Usuario.invitarAdministrador("Luis", "Mora", "luis@correo.com", AHORA)
                .cambiarContrasena("hash", DESPUES);

        assertThat(u.estadoCuenta()).isEqualTo(EstadoCuenta.ACTIVA);
        assertThat(u.puedeIniciarSesion()).isTrue();
    }

    @Test
    @DisplayName("dado un invitado sin apellido, cuando se crea, entonces se rechaza")
    void apellidoObligatorio() {
        assertThatThrownBy(() -> Usuario.invitarAdministrador("Luis", " ", "luis@correo.com", AHORA))
                .isInstanceOf(DatosInvalidosException.class)
                .hasMessageContaining("apellido");
    }

    @Test
    @DisplayName("dada una cuenta activa, cuando se desactiva y se reactiva, entonces conserva su contraseña")
    void desactivarYReactivar() {
        Usuario activa = Usuario.crearAdministradorInicial("Ana", "Pérez", "ana@correo.com", "hash", AHORA);

        Usuario inactiva = activa.desactivar(DESPUES);
        assertThat(inactiva.estadoCuenta()).isEqualTo(EstadoCuenta.INACTIVA);
        assertThat(inactiva.puedeIniciarSesion()).isFalse();
        assertThat(inactiva.getFechaActualizacion()).isEqualTo(DESPUES);

        Usuario reactivada = inactiva.reactivar(DESPUES);
        assertThat(reactivada.estadoCuenta()).isEqualTo(EstadoCuenta.ACTIVA);
        assertThat(reactivada.getHashContrasena()).isEqualTo("hash");
    }

    @Test
    @DisplayName("dado un enlace, cuando se consulta su vigencia, entonces solo sirve sin usar y antes de vencer")
    void vigenciaDelEnlace() {
        TokenRecuperacion nuevo = TokenRecuperacion.emitir(1L, "t", AHORA);
        assertThat(nuevo.estaVigente(AHORA)).isTrue();
        assertThat(nuevo.estaVigente(AHORA.plus(TokenRecuperacion.VIGENCIA))).isFalse();
        TokenRecuperacion usado = TokenRecuperacion.reconstituir(1L, 1L, "h", AHORA, AHORA.plusSeconds(1800), AHORA);
        assertThat(usado.estaVigente(AHORA)).isFalse();
    }
}
