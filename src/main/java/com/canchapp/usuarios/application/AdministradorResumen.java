package com.canchapp.usuarios.application;

import com.canchapp.usuarios.domain.EstadoCuenta;
import com.canchapp.usuarios.domain.TokenRecuperacion;
import com.canchapp.usuarios.domain.TokenRecuperacionRepository;
import com.canchapp.usuarios.domain.Usuario;

import java.time.Instant;

/**
 * Una cuenta de administrador tal como la muestra el panel (RF-22), con el estado y la
 * invitación ya resueltos: el panel no calcula si el enlace venció (AGENTS.md §4).
 *
 * @param invitacionVenceEn  cuándo vence el último enlace de invitación; {@code null} si la cuenta
 *                           no está {@link EstadoCuenta#INVITADA} o nunca se le envió uno
 * @param invitacionVencida  {@code true} si está invitada y su enlace ya no sirve: hay que reenviarlo
 */
public record AdministradorResumen(Usuario usuario, EstadoCuenta estado, Instant invitacionVenceEn,
                                   boolean invitacionVencida) {

    /** Resume la cuenta consultando su último enlace solo si todavía está invitada. */
    static AdministradorResumen de(Usuario usuario, TokenRecuperacionRepository tokens, Instant ahora) {
        EstadoCuenta estado = usuario.estadoCuenta();
        if (estado != EstadoCuenta.INVITADA) {
            return new AdministradorResumen(usuario, estado, null, false);
        }
        TokenRecuperacion ultimo = tokens.findUltimoDe(usuario.getId()).orElse(null);
        boolean vigente = ultimo != null && ultimo.estaVigente(ahora);
        return new AdministradorResumen(usuario, estado, vigente ? ultimo.getVenceEn() : null, !vigente);
    }
}
