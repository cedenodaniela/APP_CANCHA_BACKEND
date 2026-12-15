package com.canchapp.notificaciones.web;

import com.canchapp.notificaciones.application.ConfiguracionPushWeb;
import com.canchapp.notificaciones.application.ConsultarAvisosUseCase;
import com.canchapp.notificaciones.application.ConsultarAvisosUseCase.PaginaAvisos;
import com.canchapp.notificaciones.application.RegistrarDispositivoUseCase;
import com.canchapp.notificaciones.domain.TipoAviso;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * Avisos y notificaciones push (RF-16), para el cliente y el administrador: cada uno ve y marca solo
 * los suyos, y registra los celulares donde quiere recibir los push.
 */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAnyRole('CLIENTE', 'ADMINISTRADOR')")
public class AvisoController {

    /** Un aviso de la pantalla «Avisos». {@code reservaId} permite abrir la reserva desde el aviso. */
    public record AvisoRespuesta(Long id, TipoAviso tipo, String titulo, String mensaje, Long reservaId,
                                 Instant creadoEn, boolean leido) {
    }

    public record PaginaAvisosRespuesta(List<AvisoRespuesta> avisos, int pagina, int tamano, long total,
                                        long noLeidos) {
    }

    public record NoLeidosRespuesta(long noLeidos) {
    }

    /** El token de Firebase Cloud Messaging del celular o del navegador del panel. */
    public record DispositivoSolicitud(String token) {
    }

    private final ConsultarAvisosUseCase avisos;
    private final RegistrarDispositivoUseCase dispositivos;
    private final ConfiguracionPushWeb pushWeb;

    public AvisoController(ConsultarAvisosUseCase avisos, RegistrarDispositivoUseCase dispositivos,
                           ConfiguracionPushWeb pushWeb) {
        this.avisos = avisos;
        this.dispositivos = dispositivos;
        this.pushWeb = pushWeb;
    }

    /**
     * Configuración web pública de Firebase para las notificaciones del navegador del panel (DERCAS 0.9).
     *
     * @return 200; {@code activa = false} y sin datos si el ambiente no las tiene configuradas
     */
    @GetMapping("/avisos/push-web")
    public ConfiguracionPushWeb pushWeb() {
        return pushWeb;
    }

    /**
     * @param pagina desde 0
     * @param tamano de 1 a 50
     * @return 200 con los avisos del usuario, del más nuevo al más viejo, y cuántos no ha leído
     */
    @GetMapping("/avisos")
    public PaginaAvisosRespuesta listar(@RequestParam(defaultValue = "0") int pagina,
                                        @RequestParam(defaultValue = "20") int tamano, Authentication sesion) {
        PaginaAvisos p = avisos.listar(usuario(sesion), pagina, tamano);
        return new PaginaAvisosRespuesta(p.avisos().stream()
                .map(a -> new AvisoRespuesta(a.id(), a.aviso().tipo(), a.aviso().titulo(), a.aviso().mensaje(),
                        a.aviso().reservaId(), a.aviso().creadoEn(), a.leido()))
                .toList(), p.pagina(), p.tamano(), p.total(), p.noLeidos());
    }

    /** @return 200 con cuántos avisos faltan por leer, para la insignia */
    @GetMapping("/avisos/no-leidos")
    public NoLeidosRespuesta noLeidos(Authentication sesion) {
        return new NoLeidosRespuesta(avisos.noLeidos(usuario(sesion)));
    }

    /** @return 204; 404 si el aviso no existe o es de otro usuario */
    @PostMapping("/avisos/{id}/leido")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void marcarLeido(@PathVariable Long id, Authentication sesion) {
        avisos.marcarLeido(id, usuario(sesion));
    }

    /** @return 204: todos los avisos del usuario quedan leídos */
    @PostMapping("/avisos/leidos")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void marcarTodosLeidos(Authentication sesion) {
        avisos.marcarTodosLeidos(usuario(sesion));
    }

    /** Registra el celular para recibir los push del usuario. @return 204; 400 si falta el token */
    @PostMapping("/dispositivos")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void registrarDispositivo(@RequestBody DispositivoSolicitud solicitud, Authentication sesion) {
        dispositivos.registrar(usuario(sesion), solicitud == null ? null : solicitud.token());
    }

    /**
     * Al cerrar sesión: ese celular deja de recibir los push del usuario. El token va en el cuerpo y no en
     * la URL, para que no quede en los registros de acceso. @return 204; 400 si falta el token
     */
    @PostMapping("/dispositivos/baja")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void eliminarDispositivo(@RequestBody DispositivoSolicitud solicitud, Authentication sesion) {
        dispositivos.eliminar(usuario(sesion), solicitud == null ? null : solicitud.token());
    }

    private static Long usuario(Authentication sesion) {
        return Long.valueOf(sesion.getName());
    }
}
