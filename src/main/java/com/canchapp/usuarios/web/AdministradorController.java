package com.canchapp.usuarios.web;

import com.canchapp.usuarios.application.AdministradorResumen;
import com.canchapp.usuarios.application.CambiarEstadoAdministradorUseCase;
import com.canchapp.usuarios.application.InvitarAdministradorUseCase;
import com.canchapp.usuarios.application.ListarAdministradoresUseCase;
import com.canchapp.usuarios.application.ReenviarInvitacionUseCase;
import com.canchapp.usuarios.application.ResultadoInvitacion;
import com.canchapp.usuarios.domain.DatosInvalidosException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.Instant;
import java.util.List;

/**
 * Cuentas de administrador del panel web (RF-22): listar, invitar, reenviar la invitación,
 * desactivar y reactivar. Solo las usa un administrador.
 * <p>
 * El estado de cada cuenta y de su invitación llegan resueltos: el panel no calcula si un enlace
 * venció ni si se puede desactivar una cuenta (AGENTS.md §4).
 */
@RestController
@RequestMapping("/api/v1/administradores")
@PreAuthorize("hasRole('ADMINISTRADOR')")
public class AdministradorController {

    /** Cuerpo de {@code POST}: nombre, apellido y correo del administrador nuevo. */
    public record SolicitudInvitacion(String nombre, String apellido, String email) {
    }

    /** Cuerpo de {@code PATCH /{id}/estado}. */
    public record SolicitudEstado(Boolean activo) {
    }

    /**
     * Una cuenta de administrador. Nunca incluye la contraseña ni su hash.
     *
     * @param estado            «ACTIVA», «INVITADA» o «INACTIVA»
     * @param invitacionVenceEn cuándo vence el enlace de una cuenta invitada; {@code null} si no aplica o ya venció
     * @param invitacionVencida la cuenta está invitada y su enlace ya no sirve: hay que reenviarlo
     * @param cuentaPropia      es la cuenta de la sesión: el panel no ofrece desactivarla
     */
    public record AdministradorRespuesta(Long id, String nombre, String apellido, String email, String estado,
                                         Instant invitacionVenceEn, boolean invitacionVencida, boolean cuentaPropia) {
    }

    /** Respuesta de invitar y reenviar: la cuenta y el texto que muestra el panel. */
    public record InvitacionRespuesta(AdministradorRespuesta administrador, boolean correoEnviado, String mensaje) {
    }

    private final ListarAdministradoresUseCase listar;
    private final InvitarAdministradorUseCase invitar;
    private final ReenviarInvitacionUseCase reenviar;
    private final CambiarEstadoAdministradorUseCase cambiarEstado;

    public AdministradorController(ListarAdministradoresUseCase listar, InvitarAdministradorUseCase invitar,
                                   ReenviarInvitacionUseCase reenviar, CambiarEstadoAdministradorUseCase cambiarEstado) {
        this.listar = listar;
        this.invitar = invitar;
        this.reenviar = reenviar;
        this.cambiarEstado = cambiarEstado;
    }

    /** @return 200 con las cuentas de administrador ordenadas por nombre; 403 si no es administrador */
    @GetMapping
    public List<AdministradorRespuesta> listar(@AuthenticationPrincipal Jwt jwt) {
        Long sesion = idDe(jwt);
        return listar.ejecutar().stream().map(a -> aRespuesta(a, sesion)).toList();
    }

    /**
     * Crea la cuenta sin contraseña y envía el enlace de invitación.
     *
     * @return 201 con la cuenta y el mensaje (también si el correo no salió: {@code correoEnviado}
     *         es {@code false}); 400 {@code DATOS_INVALIDOS}; 409 {@code CORREO_YA_REGISTRADO}
     */
    @PostMapping
    @Transactional
    public ResponseEntity<InvitacionRespuesta> invitar(@RequestBody SolicitudInvitacion solicitud,
                                                       @AuthenticationPrincipal Jwt jwt) {
        ResultadoInvitacion resultado = invitar.ejecutar(solicitud.nombre(), solicitud.apellido(), solicitud.email());
        InvitacionRespuesta cuerpo = aRespuesta(resultado, idDe(jwt));
        return ResponseEntity.created(URI.create("/api/v1/administradores/" + cuerpo.administrador().id()))
                .body(cuerpo);
    }

    /**
     * Emite un enlace nuevo y anula el anterior.
     *
     * @return 200 con la cuenta y el mensaje; 404 si no existe; 409 {@code INVITACION_NO_APLICA}
     *         si ya tiene contraseña o está desactivada
     */
    @PostMapping("/{id}/invitacion")
    @Transactional
    public InvitacionRespuesta reenviar(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        return aRespuesta(reenviar.ejecutar(id), idDe(jwt));
    }

    /**
     * Desactiva o reactiva otra cuenta de administrador.
     *
     * @return 200 con la cuenta; 400 si falta {@code activo}; 404 si no existe; 409
     *         {@code CUENTA_PROPIA} o {@code ULTIMO_ADMINISTRADOR}
     */
    @PatchMapping("/{id}/estado")
    @Transactional
    public AdministradorRespuesta cambiarEstado(@PathVariable Long id, @RequestBody SolicitudEstado solicitud,
                                                @AuthenticationPrincipal Jwt jwt) {
        if (solicitud.activo() == null) {
            throw new DatosInvalidosException("Indica si la cuenta queda activa.");
        }
        Long sesion = idDe(jwt);
        return aRespuesta(cambiarEstado.ejecutar(sesion, id, solicitud.activo()), sesion);
    }

    private static Long idDe(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }

    private static InvitacionRespuesta aRespuesta(ResultadoInvitacion r, Long sesion) {
        return new InvitacionRespuesta(aRespuesta(r.administrador(), sesion), r.correoEnviado(), r.mensaje());
    }

    static AdministradorRespuesta aRespuesta(AdministradorResumen a, Long sesion) {
        var u = a.usuario();
        return new AdministradorRespuesta(u.getId(), u.getNombre(), u.getApellido(), u.getEmail(), a.estado().name(),
                a.invitacionVenceEn(), a.invitacionVencida(), u.getId().equals(sesion));
    }
}
