package com.canchapp.usuarios.application;

import com.canchapp.usuarios.application.ActualizarPerfilUseCase.DatosPerfil;
import com.canchapp.usuarios.domain.CodificadorContrasena;
import com.canchapp.usuarios.domain.ContrasenaActualIncorrectaException;
import com.canchapp.usuarios.domain.CuentaNoDisponibleException;
import com.canchapp.usuarios.domain.DatosInvalidosException;
import com.canchapp.usuarios.domain.Rol;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Mi perfil (RF-24)")
class PerfilUseCasesTest {

    private static final Instant CREADA = Instant.parse("2026-11-01T15:00:00Z");
    private static final Instant AHORA = Instant.parse("2026-12-14T15:00:00Z");

    private UsuarioRepository usuarios;
    private CodificadorContrasena codificador;
    private Clock reloj;

    @BeforeEach
    void preparar() {
        usuarios = mock(UsuarioRepository.class);
        codificador = mock(CodificadorContrasena.class);
        reloj = Clock.fixed(AHORA, ZoneId.of("America/Guayaquil"));
        when(usuarios.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private void existe(boolean activa) {
        when(usuarios.findById(7L)).thenReturn(Optional.of(Usuario.reconstituir(7L, "Ana", "Pérez",
                "ana@correo.com", "0991111111", "hash-actual", Rol.CLIENTE, activa, CREADA, CREADA)));
    }

    @Nested
    @DisplayName("Editar los datos")
    class Editar {

        private ActualizarPerfilUseCase caso;

        @BeforeEach
        void preparar() {
            caso = new ActualizarPerfilUseCase(usuarios, reloj);
        }

        @Test
        @DisplayName("dado un cliente, cuando cambia sus datos, entonces se guardan con el correo y el rol de siempre")
        void guardaLosDatosNuevos() {
            existe(true);

            Usuario guardado = caso.ejecutar(7L, new DatosPerfil("Ana María", "Pérez", "0992222222"));

            assertThat(guardado.getNombre()).isEqualTo("Ana María");
            assertThat(guardado.getTelefono()).isEqualTo("0992222222");
            assertThat(guardado.getEmail()).isEqualTo("ana@correo.com");
            assertThat(guardado.getRol()).isEqualTo(Rol.CLIENTE);
            assertThat(guardado.getFechaActualizacion()).isEqualTo(AHORA);
        }

        @Test
        @DisplayName("dado un nombre vacío, cuando guarda, entonces se rechaza y no se guarda nada")
        void nombreVacioNoGuarda() {
            existe(true);

            assertThatThrownBy(() -> caso.ejecutar(7L, new DatosPerfil(" ", "Pérez", null)))
                    .isInstanceOf(DatosInvalidosException.class);
            verify(usuarios, never()).save(any());
        }

        @Test
        @DisplayName("dada una cuenta desactivada, cuando guarda, entonces su sesión ya no vale")
        void cuentaDesactivada() {
            existe(false);

            assertThatThrownBy(() -> caso.ejecutar(7L, new DatosPerfil("Ana", "Pérez", null)))
                    .isInstanceOf(CuentaNoDisponibleException.class);
        }
    }

    @Nested
    @DisplayName("Cambiar la contraseña")
    class Contrasena {

        private CambiarContrasenaUseCase caso;

        @BeforeEach
        void preparar() {
            caso = new CambiarContrasenaUseCase(usuarios, codificador, reloj);
            existe(true);
        }

        @Test
        @DisplayName("dada la contraseña actual correcta, cuando cambia a una válida, entonces se guarda codificada")
        void cambiaLaContrasena() {
            when(codificador.coincide("actual-123", "hash-actual")).thenReturn(true);
            when(codificador.codificar("nueva-1234")).thenReturn("hash-nuevo");

            caso.ejecutar(7L, "actual-123", "nueva-1234");

            ArgumentCaptor<Usuario> guardado = ArgumentCaptor.forClass(Usuario.class);
            verify(usuarios).save(guardado.capture());
            assertThat(guardado.getValue().getHashContrasena()).isEqualTo("hash-nuevo");
        }

        @Test
        @DisplayName("dada una contraseña actual incorrecta, cuando cambia, entonces se rechaza y no cambia nada")
        void actualIncorrecta() {
            when(codificador.coincide("otra", "hash-actual")).thenReturn(false);

            assertThatThrownBy(() -> caso.ejecutar(7L, "otra", "nueva-1234"))
                    .isInstanceOf(ContrasenaActualIncorrectaException.class)
                    .hasMessage("La contraseña actual no es correcta.");
            verify(usuarios, never()).save(any());
        }

        @Test
        @DisplayName("dada una contraseña nueva de 7 caracteres, cuando cambia, entonces se rechaza como en el registro")
        void nuevaCorta() {
            when(codificador.coincide("actual-123", "hash-actual")).thenReturn(true);

            assertThatThrownBy(() -> caso.ejecutar(7L, "actual-123", "1234567"))
                    .isInstanceOf(DatosInvalidosException.class)
                    .hasMessageContaining("8 caracteres");
            verify(usuarios, never()).save(any());
        }

        @Test
        @DisplayName("dada la contraseña actual vacía, cuando cambia, entonces se rechaza sin consultar el codificador")
        void actualVacia() {
            assertThatThrownBy(() -> caso.ejecutar(7L, null, "nueva-1234"))
                    .isInstanceOf(ContrasenaActualIncorrectaException.class);
            verify(codificador, never()).coincide(any(), any());
        }
    }
}
