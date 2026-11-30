package com.canchapp.notificaciones.infrastructure;

import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.infrastructure.entity.AvisoEntity;
import com.canchapp.notificaciones.infrastructure.entity.AvisoJpa;
import com.canchapp.shared.infrastructure.ConfiguracionTiempo;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Adaptador de {@link Notificador} hasta RF-16: guarda el aviso para que el usuario lo vea después.
 * Con RF-16 se agrega el envío push con Firebase; los avisos guardados siguen sirviendo para la
 * pantalla de avisos del cliente.
 */
@Component
public class NotificadorEnBaseDeDatos implements Notificador {

    private final AvisoJpa avisos;

    public NotificadorEnBaseDeDatos(AvisoJpa avisos) {
        this.avisos = avisos;
    }

    @Override
    public void notificar(Aviso aviso) {
        avisos.save(aEntidad(aviso));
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
        try {
            avisos.saveAndFlush(aEntidad(aviso));
            return true;
        } catch (DataIntegrityViolationException yaExistia) {
            return false;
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
