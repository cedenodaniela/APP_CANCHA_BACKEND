package com.canchapp.usuarios.application;

import com.canchapp.usuarios.domain.AdministradorNoEncontradoException;
import com.canchapp.usuarios.domain.CorreoYaRegistradoException;
import com.canchapp.usuarios.domain.EnviadorCorreoInvitacion;
import com.canchapp.usuarios.domain.EstadoCuenta;
import com.canchapp.usuarios.domain.OperacionAdministradorInvalidaException;
import com.canchapp.usuarios.domain.Rol;
import com.canchapp.usuarios.domain.TokenRecuperacion;
import com.canchapp.usuarios.domain.TokenRecuperacionRepository;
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
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Usuarios administradores (RF-22)")
class AdministradoresUseCasesTest {

    private static final Instant AHORA = Instant.parse("2026-12-08T15:00:00Z");
    private static final String URL = "http://panel/crear-contrasena";

    private UsuarioRepository usuarios;
    private TokenRecuperacionRepository tokens;
    private EnviadorCorreoInvitacion correo;
    private Clock reloj;

    @BeforeEach
    void preparar() {
        usuarios = mock(UsuarioRepository.class);
        tokens = mock(TokenRecuperacionRepository.class);
        correo = mock(EnviadorCorreoInvitacion.class);
        reloj = Clock.fixed(AHORA, ZoneId.of("America/Guayaquil"));
        when(tokens.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(usuarios.save(any())).thenAnswer(inv -> {
            Usuario u = inv.getArgument(0);
            return u.getId() != null ? u : Usuario.reconstituir(9L, u.getNombre(), u.getApellido(), u.getEmail(),
                    u.getTelefono(), u.getHashContrasena(), u.getRol(), u.isActivo(),
                    u.getFechaCreacion(), u.getFechaActualizacion());
        });
    }

    private static Usuario admin(long id, String hash, boolean activo) {
        return Usuario.reconstituir(id, "Admin" + id, "Prueba", "admin" + id + "@correo.com", null, hash,
                Rol.ADMINISTRADOR, activo, AHORA, AHORA);
    }

    private static TokenRecuperacion enlace(Long usuarioId, Instant venceEn, Instant usadoEn) {
        return TokenRecuperacion.reconstituir(1L, usuarioId, "h", AHORA.minusSeconds(60), venceEn, usadoEn);
    }

    @Nested
    @DisplayName("Listar")
    class Listar {

        @Test
        @DisplayName("dadas cuentas activa, invitada vigente, invitada vencida e inactiva, cuando se listan, entonces cada una trae su estado resuelto")
        void estadosResueltos() {
            when(usuarios.findAdministradores()).thenReturn(List.of(
                    admin(1, "hash", true), admin(2, null, true), admin(3, null, true), admin(4, "hash", false)));
            Instant vence = AHORA.plusSeconds(600);
            when(tokens.findUltimoDe(2L)).thenReturn(Optional.of(enlace(2L, vence, null)));
            when(tokens.findUltimoDe(3L)).thenReturn(Optional.of(enlace(3L, AHORA.minusSeconds(1), null)));

            List<AdministradorResumen> lista = new ListarAdministradoresUseCase(usuarios, tokens, reloj).ejecutar();

            assertThat(lista).extracting(AdministradorResumen::estado).containsExactly(
                    EstadoCuenta.ACTIVA, EstadoCuenta.INVITADA, EstadoCuenta.INVITADA, EstadoCuenta.INACTIVA);
            assertThat(lista.get(1).invitacionVenceEn()).isEqualTo(vence);
            assertThat(lista.get(1).invitacionVencida()).isFalse();
            assertThat(lista.get(2).invitacionVenceEn()).isNull();
            assertThat(lista.get(2).invitacionVencida()).isTrue();
            assertThat(lista.get(0).invitacionVencida()).isFalse();
            verify(tokens, never()).findUltimoDe(1L);
        }
    }

    @Nested
    @DisplayName("Invitar")
    class Invitar {

        private InvitarAdministradorUseCase casoDeUso;

        @BeforeEach
        void preparar() {
            casoDeUso = new InvitarAdministradorUseCase(usuarios, tokens, () -> "token-invitacion", correo, reloj, URL);
        }

        @Test
        @DisplayName("dado un correo nuevo, cuando invita, entonces crea la cuenta sin contraseña, guarda solo el hash y envía el enlace de 30 minutos")
        void invita() {
            when(correo.enviar(anyString(), anyString(), anyString())).thenReturn(true);
            when(tokens.findUltimoDe(9L)).thenReturn(Optional.of(
                    TokenRecuperacion.emitir(9L, "token-invitacion", AHORA)));

            ResultadoInvitacion r = casoDeUso.ejecutar("Luis", "Mora", "Luis@Correo.com");

            ArgumentCaptor<Usuario> guardado = ArgumentCaptor.forClass(Usuario.class);
            verify(usuarios).save(guardado.capture());
            assertThat(guardado.getValue().getRol()).isEqualTo(Rol.ADMINISTRADOR);
            assertThat(guardado.getValue().getHashContrasena()).isNull();
            ArgumentCaptor<TokenRecuperacion> token = ArgumentCaptor.forClass(TokenRecuperacion.class);
            verify(tokens).save(token.capture());
            assertThat(token.getValue().getHashToken()).isEqualTo(TokenRecuperacion.hash("token-invitacion"));
            assertThat(token.getValue().getVenceEn()).isEqualTo(AHORA.plus(TokenRecuperacion.VIGENCIA));
            verify(correo).enviar("luis@correo.com", "Luis", URL + "?token=token-invitacion");
            assertThat(r.correoEnviado()).isTrue();
            assertThat(r.administrador().estado()).isEqualTo(EstadoCuenta.INVITADA);
            assertThat(r.mensaje()).contains("luis@correo.com").contains("30 minutos");
        }

        @Test
        @DisplayName("dado un correo ya registrado, cuando invita, entonces responde CORREO_YA_REGISTRADO y no envía nada")
        void correoDuplicado() {
            when(usuarios.existsByEmail("luis@correo.com")).thenReturn(true);

            assertThatThrownBy(() -> casoDeUso.ejecutar("Luis", "Mora", "luis@correo.com"))
                    .isInstanceOf(CorreoYaRegistradoException.class);
            verify(usuarios, never()).save(any());
            verifyNoInteractions(tokens, correo);
        }

        @Test
        @DisplayName("dado que el correo no sale, cuando invita, entonces la cuenta queda creada y el mensaje pide reenviar")
        void correoNoSale() {
            when(correo.enviar(anyString(), anyString(), anyString())).thenReturn(false);

            ResultadoInvitacion r = casoDeUso.ejecutar("Luis", "Mora", "luis@correo.com");

            verify(usuarios).save(any());
            assertThat(r.correoEnviado()).isFalse();
            assertThat(r.mensaje()).contains("Reenviar invitación");
        }
    }

    @Nested
    @DisplayName("Reenviar la invitación")
    class Reenviar {

        private ReenviarInvitacionUseCase casoDeUso;

        @BeforeEach
        void preparar() {
            casoDeUso = new ReenviarInvitacionUseCase(usuarios, tokens, () -> "token-nuevo", correo, reloj, URL);
        }

        @Test
        @DisplayName("dada una invitación vencida, cuando se reenvía, entonces anula los enlaces anteriores y envía uno nuevo")
        void reenvia() {
            when(usuarios.findById(2L)).thenReturn(Optional.of(admin(2, null, true)));
            when(correo.enviar(anyString(), anyString(), anyString())).thenReturn(true);

            ResultadoInvitacion r = casoDeUso.ejecutar(2L);

            verify(tokens).anularPendientes(2L, AHORA);
            verify(correo).enviar("admin2@correo.com", "Admin2", URL + "?token=token-nuevo");
            assertThat(r.correoEnviado()).isTrue();
        }

        @Test
        @DisplayName("dada una cuenta que ya creó su contraseña, cuando se reenvía, entonces responde INVITACION_NO_APLICA")
        void yaTieneContrasena() {
            when(usuarios.findById(1L)).thenReturn(Optional.of(admin(1, "hash", true)));

            assertThatThrownBy(() -> casoDeUso.ejecutar(1L))
                    .isInstanceOf(OperacionAdministradorInvalidaException.class)
                    .hasFieldOrPropertyWithValue("codigo", "INVITACION_NO_APLICA");
            verifyNoInteractions(tokens, correo);
        }

        @Test
        @DisplayName("dada una cuenta desactivada, cuando se reenvía, entonces pide reactivarla primero")
        void desactivada() {
            when(usuarios.findById(2L)).thenReturn(Optional.of(admin(2, null, false)));

            assertThatThrownBy(() -> casoDeUso.ejecutar(2L))
                    .isInstanceOf(OperacionAdministradorInvalidaException.class)
                    .hasMessageContaining("Reactívala");
        }

        @Test
        @DisplayName("dado el id de un cliente, cuando se reenvía, entonces responde ADMINISTRADOR_NO_ENCONTRADO")
        void noEsAdministrador() {
            when(usuarios.findById(5L)).thenReturn(Optional.of(Usuario.reconstituir(5L, "Ana", "Pérez",
                    "ana@correo.com", null, "hash", Rol.CLIENTE, true, AHORA, AHORA)));

            assertThatThrownBy(() -> casoDeUso.ejecutar(5L)).isInstanceOf(AdministradorNoEncontradoException.class);
        }
    }

    @Nested
    @DisplayName("Desactivar y reactivar")
    class CambiarEstado {

        private CambiarEstadoAdministradorUseCase casoDeUso;

        @BeforeEach
        void preparar() {
            casoDeUso = new CambiarEstadoAdministradorUseCase(usuarios, tokens, reloj);
        }

        @Test
        @DisplayName("dados dos administradores activos, cuando uno desactiva al otro, entonces queda INACTIVA y se anulan sus enlaces")
        void desactiva() {
            when(usuarios.bloquearAdministradoresActivos()).thenReturn(List.of(admin(1, "hash", true), admin(2, "hash", true)));
            when(usuarios.findById(2L)).thenReturn(Optional.of(admin(2, "hash", true)));

            AdministradorResumen r = casoDeUso.ejecutar(1L, 2L, false);

            assertThat(r.estado()).isEqualTo(EstadoCuenta.INACTIVA);
            verify(tokens).anularPendientes(2L, AHORA);
        }

        @Test
        @DisplayName("dado que es su propia cuenta, cuando intenta desactivarla, entonces responde CUENTA_PROPIA")
        void cuentaPropia() {
            assertThatThrownBy(() -> casoDeUso.ejecutar(1L, 1L, false))
                    .isInstanceOf(OperacionAdministradorInvalidaException.class)
                    .hasFieldOrPropertyWithValue("codigo", "CUENTA_PROPIA");
            verifyNoInteractions(usuarios);
        }

        @Test
        @DisplayName("dado que la otra cuenta es la única que puede entrar, cuando se desactiva, entonces responde ULTIMO_ADMINISTRADOR")
        void ultimoAdministrador() {
            // El solicitante (1) ya fue desactivado por otra sesión; solo 2 y un invitado sin contraseña siguen activos.
            when(usuarios.bloquearAdministradoresActivos()).thenReturn(List.of(admin(2, "hash", true), admin(3, null, true)));
            when(usuarios.findById(2L)).thenReturn(Optional.of(admin(2, "hash", true)));

            assertThatThrownBy(() -> casoDeUso.ejecutar(1L, 2L, false))
                    .isInstanceOf(OperacionAdministradorInvalidaException.class)
                    .hasFieldOrPropertyWithValue("codigo", "ULTIMO_ADMINISTRADOR")
                    .hasMessage("No se puede desactivar el último administrador activo.");
            verify(usuarios, never()).save(any());
            verify(tokens, never()).anularPendientes(any(), any());
        }

        @Test
        @DisplayName("dada una cuenta inactiva, cuando se reactiva, entonces queda ACTIVA sin bloquear las demás")
        void reactiva() {
            when(usuarios.findById(2L)).thenReturn(Optional.of(admin(2, "hash", false)));

            AdministradorResumen r = casoDeUso.ejecutar(1L, 2L, true);

            assertThat(r.estado()).isEqualTo(EstadoCuenta.ACTIVA);
            verify(usuarios, never()).bloquearAdministradoresActivos();
        }

        @Test
        @DisplayName("dada una cuenta ya inactiva, cuando se desactiva otra vez, entonces no cambia nada")
        void idempotente() {
            when(usuarios.bloquearAdministradoresActivos()).thenReturn(List.of(admin(1, "hash", true)));
            when(usuarios.findById(2L)).thenReturn(Optional.of(admin(2, "hash", false)));

            AdministradorResumen r = casoDeUso.ejecutar(1L, 2L, false);

            assertThat(r.estado()).isEqualTo(EstadoCuenta.INACTIVA);
            verify(usuarios, never()).save(any());
        }

        @Test
        @DisplayName("dado un id que no es de administrador, cuando se cambia el estado, entonces responde ADMINISTRADOR_NO_ENCONTRADO")
        void noEncontrado() {
            when(usuarios.findById(8L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> casoDeUso.ejecutar(1L, 8L, true))
                    .isInstanceOf(AdministradorNoEncontradoException.class);
        }
    }
}
