package com.canchapp.notificaciones.infrastructure;

import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.AvisoGuardado;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.notificaciones.infrastructure.entity.AvisoEntity;
import com.canchapp.notificaciones.infrastructure.entity.AvisoJpa;
import com.canchapp.shared.infrastructure.ConfiguracionTiempo;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;

/**
 * Adaptador de {@link Notificador}: guarda el aviso para la pantalla «Avisos» y le pide al
 * {@link DespachadorPush} que lo envíe por push cuando la transacción termine (RF-16). También publica
 * {@link AvisoGuardado}, que lo lleva en vivo al panel o la app abiertos (DERCAS 0.9).
 */
@Component
public class NotificadorEnBaseDeDatos implements Notificador {

    private final AvisoJpa avisos;
    private final UsuarioRepository usuarios;
    private final DespachadorPush push;
    private final ApplicationEventPublisher eventos;

    public NotificadorEnBaseDeDatos(AvisoJpa avisos, UsuarioRepository usuarios, DespachadorPush push,
                                    ApplicationEventPublisher eventos) {
        this.avisos = avisos;
        this.usuarios = usuarios;
        this.push = push;
        this.eventos = eventos;
    }

    @Override
    public void notificar(Aviso aviso) {
        AvisoEntity guardado = avisos.save(aEntidad(aviso));
        eventos.publishEvent(new AvisoGuardado(guardado.getId(), aviso));
        push.programar(aviso);
    }

    /**
     * Revisa primero si ya existe; si dos tareas llegan a la vez, el índice único
     * {@code ux_aviso_una_vez_por_reserva} (V9) rechaza el segundo y aquí se ignora.
     */
    @Override
    public boolean notificarUnaVez(Aviso aviso) {
        if (aviso.reservaId() != null && avisos.existsByReservaIdAndTipo(aviso.reservaId(), aviso.tipo())) {
            return false;
        }
        AvisoEntity guardado;
        try {
            guardado = avisos.saveAndFlush(aEntidad(aviso));
        } catch (DataIntegrityViolationException yaExistia) {
            return false;
        }
        eventos.publishEvent(new AvisoGuardado(guardado.getId(), aviso));
        push.programar(aviso);
        return true;
    }

    @Override
    public void notificarAdministradores(Long reservaId, TipoAviso tipo, String titulo, String mensaje, Instant creadoEn) {
        for (Usuario admin : usuarios.findAdministradoresActivos()) {
            notificar(new Aviso(admin.getId(), reservaId, tipo, titulo, mensaje, creadoEn));
        }
    }

    private static AvisoEntity aEntidad(Aviso aviso) {
        AvisoEntity e = new AvisoEntity();
        e.setUsuarioId(aviso.usuarioId());
        e.setReservaId(aviso.reservaId());
        e.setTipo(aviso.tipo());
        e.setTitulo(aviso.titulo());
        e.setMensaje(aviso.mensaje());
        e.setFechaCreacion(LocalDateTime.ofInstant(aviso.creadoEn(), ConfiguracionTiempo.ZONA_COMPLEJO));
        return e;
    }
}
