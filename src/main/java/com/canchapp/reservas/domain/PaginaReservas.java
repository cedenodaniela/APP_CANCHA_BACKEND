package com.canchapp.reservas.domain;

import java.util.List;

/**
 * Una página de reservas (RF-14). La app pide la siguiente mientras {@code hayMas} sea verdadero; así
 * nunca se carga un historial completo de una vez.
 *
 * @param pagina empieza en 0
 */
public record PaginaReservas(List<Reserva> reservas, int pagina, boolean hayMas) {

    public PaginaReservas {
        reservas = List.copyOf(reservas);
    }
}
