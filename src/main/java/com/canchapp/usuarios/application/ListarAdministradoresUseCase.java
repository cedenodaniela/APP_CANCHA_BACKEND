package com.canchapp.usuarios.application;

import com.canchapp.usuarios.domain.TokenRecuperacionRepository;
import com.canchapp.usuarios.domain.UsuarioRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Lista las cuentas de administrador con su estado y el de su invitación (RF-22).
 *
 * @see "RF-22 · Configuración del complejo y usuarios administradores"
 */
public class ListarAdministradoresUseCase {

    private final UsuarioRepository usuarios;
    private final TokenRecuperacionRepository tokens;
    private final Clock reloj;

    public ListarAdministradoresUseCase(UsuarioRepository usuarios, TokenRecuperacionRepository tokens, Clock reloj) {
        this.usuarios = usuarios;
        this.tokens = tokens;
        this.reloj = reloj;
    }

    public List<AdministradorResumen> ejecutar() {
        Instant ahora = reloj.instant();
        return usuarios.findAdministradores().stream()
                .map(u -> AdministradorResumen.de(u, tokens, ahora))
                .toList();
    }
}
