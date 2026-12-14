package com.canchapp.usuarios.web;

import com.canchapp.reservas.application.ConsultarPagoEfectivoUseCase.PagoEfectivo;
import com.canchapp.shared.infrastructure.ConfiguracionTiempo;
import com.canchapp.usuarios.application.ActualizarPerfilUseCase;
import com.canchapp.usuarios.application.ActualizarPerfilUseCase.DatosPerfil;
import com.canchapp.usuarios.application.CambiarContrasenaUseCase;
import com.canchapp.usuarios.application.ConsultarPerfilUseCase;
import com.canchapp.usuarios.application.ConsultarPerfilUseCase.DatosCliente;
import com.canchapp.usuarios.application.ConsultarPerfilUseCase.Perfil;
import com.canchapp.usuarios.application.IniciarSesionUseCase.Sesion;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.web.AuthController.LoginRespuesta;
import com.canchapp.usuarios.web.AuthController.UsuarioSesion;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * «Mi perfil» de la app móvil, para el cliente y el administrador (RF-24, pantalla 18).
 * <p>
 * Todo sale del usuario del token: no hay una ruta con id, así que nadie puede leer ni editar otra
 * cuenta. La contraseña nunca viaja en la respuesta, ni su hash.
 */
@RestController
@RequestMapping("/api/v1/usuarios/me")
public class PerfilController {

    /**
     * La cuenta del usuario.
     *
     * @param cuentaCreadaEl día en que se creó la cuenta, en la zona del complejo, para «Cliente desde…»
     * @param cliente        solo para un cliente; {@code null} para un administrador
     */
    public record PerfilRespuesta(Long id, String nombre, String apellido, String email, String telefono, String rol,
                                  LocalDate cuentaCreadaEl, ClienteRespuesta cliente) {

        static PerfilRespuesta de(Perfil perfil) {
            Usuario u = perfil.usuario();
            return new PerfilRespuesta(u.getId(), u.getNombre(), u.getApellido(), u.getEmail(), u.getTelefono(),
                    u.getRol().name(), LocalDate.ofInstant(u.getFechaCreacion(), ConfiguracionTiempo.ZONA_COMPLEJO),
                    perfil.cliente() == null ? null : ClienteRespuesta.de(perfil.cliente()));
        }
    }

    /** Lo que solo tiene un cliente: su saldo (RF-11), sus inasistencias y su pago en efectivo (RF-10). */
    public record ClienteRespuesta(@JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal saldoFavor,
                                   int inasistencias, PagoEfectivoRespuesta pagoEfectivo) {

        static ClienteRespuesta de(DatosCliente c) {
            PagoEfectivo efectivo = c.pagoEfectivo();
            return new ClienteRespuesta(c.saldoFavor(), efectivo.inasistencias(),
                    new PagoEfectivoRespuesta(efectivo.permitido(), efectivo.motivo()));
        }
    }

    /** @param motivo el mismo texto de la confirmación de la reserva; {@code null} si puede pagar en efectivo */
    public record PagoEfectivoRespuesta(boolean permitido, String motivo) {
    }

    /** Cuerpo de {@code PATCH}: lo único que se puede cambiar. Si llegan {@code email} o {@code rol}, se ignoran. */
    public record ActualizacionPerfil(String nombre, String apellido, String telefono) {
    }

    /** Cuerpo de {@code PUT /contrasena}. La confirmación de la nueva la compara la app. */
    public record CambioContrasena(String actual, String nueva) {
    }

    private final ConsultarPerfilUseCase consultar;
    private final ActualizarPerfilUseCase actualizar;
    private final CambiarContrasenaUseCase cambiarContrasena;

    public PerfilController(ConsultarPerfilUseCase consultar, ActualizarPerfilUseCase actualizar,
                            CambiarContrasenaUseCase cambiarContrasena) {
        this.consultar = consultar;
        this.actualizar = actualizar;
        this.cambiarContrasena = cambiarContrasena;
    }

    /** @return 200 con el perfil; 401 sin sesión o si la cuenta fue desactivada */
    @GetMapping
    public PerfilRespuesta perfil(Authentication sesion) {
        return PerfilRespuesta.de(consultar.ejecutar(usuario(sesion)));
    }

    /**
     * Cambia nombre, apellido y teléfono. El nombre del token no cambia hasta el próximo inicio de
     * sesión; la app actualiza el que guarda con esta respuesta.
     *
     * @return 200 con el perfil ya guardado; 400 {@code DATOS_INVALIDOS} si falta el nombre o el apellido
     */
    @PatchMapping
    public PerfilRespuesta actualizar(@RequestBody ActualizacionPerfil cuerpo, Authentication sesion) {
        Long id = usuario(sesion);
        actualizar.ejecutar(id, new DatosPerfil(cuerpo.nombre(), cuerpo.apellido(), cuerpo.telefono()));
        return PerfilRespuesta.de(consultar.ejecutar(id));
    }

    /**
     * Cambia la contraseña y cierra las sesiones de los otros dispositivos (DERCAS 0.8): el token con el
     * que se llamó también deja de servir, así que se responde uno nuevo, con el mismo cuerpo que el
     * inicio de sesión, para que quien la cambió siga dentro.
     *
     * @return 200 con el token nuevo; 400 {@code CONTRASENA_ACTUAL_INCORRECTA} si la actual no coincide, o
     *         {@code DATOS_INVALIDOS} si la nueva tiene menos de 8 caracteres; 401 si la cuenta fue
     *         desactivada
     */
    @PutMapping("/contrasena")
    public LoginRespuesta cambiarContrasena(@RequestBody CambioContrasena cuerpo, Authentication sesion) {
        Sesion nueva = cambiarContrasena.ejecutar(usuario(sesion), cuerpo.actual(), cuerpo.nueva());
        Usuario u = nueva.usuario();
        return new LoginRespuesta(nueva.token().valor(), nueva.token().expiraEn(),
                new UsuarioSesion(u.getId(), u.getNombre(), u.getRol().name()));
    }

    private static Long usuario(Authentication sesion) {
        return Long.valueOf(sesion.getName());
    }
}
