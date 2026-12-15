package com.canchapp.notificaciones.domain;

/**
 * Se publica cuando un aviso queda guardado, para mostrarlo en vivo en el panel o la app abiertos
 * (RF-16, DERCAS 0.9).
 *
 * @param id    el id con que se guardó, para marcarlo leído desde el aviso flotante
 * @param aviso el aviso guardado
 */
public record AvisoGuardado(Long id, Aviso aviso) {
}
