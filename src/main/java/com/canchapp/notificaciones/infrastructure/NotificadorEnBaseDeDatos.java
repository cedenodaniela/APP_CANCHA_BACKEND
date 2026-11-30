package com.canchapp.notificaciones.infrastructure;

import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.notificaciones.infrastructure.entity.AvisoEntity;
import com.canchapp.notificaciones.infrastructure.entity.AvisoJpa;
import com.canchapp.shared.infrastructure.ConfiguracionTiempo;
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
        AvisoEntity e = new AvisoEntity();
        e.setUsuarioId(aviso.usuarioId());
        e.setReservaId(aviso.reservaId());
        e.setTipo(aviso.tipo());
        e.setTitulo(aviso.titulo());
        e.setMensaje(aviso.mensaje());
        e.setFechaCreacion(LocalDateTime.ofInstant(aviso.creadoEn(), ConfiguracionTiempo.ZONA_COMPLEJO));
        avisos.save(e);
    }
}
