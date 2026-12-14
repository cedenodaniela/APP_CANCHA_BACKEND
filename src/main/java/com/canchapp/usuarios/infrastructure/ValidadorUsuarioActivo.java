package com.canchapp.usuarios.infrastructure;

import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Rechaza el JWT de una cuenta desactivada aunque el token no haya vencido (RF-22, RNF-02).
 * <p>
 * El token dura 24 horas y no se puede retirar. Sin esta revisión, un administrador desactivado
 * seguiría usando el panel hasta que venciera. Por eso, en cada solicitud a la API y en cada conexión
 * del tiempo real se consulta si la cuenta sigue activa. Si no, el backend responde 401 y el panel o
 * la app cierran la sesión.
 * <p>
 * Es una consulta por clave primaria por solicitud, aceptable para el volumen de un solo complejo.
 */
@Component
public class ValidadorUsuarioActivo implements OAuth2TokenValidator<Jwt> {

    static final OAuth2Error CUENTA_INACTIVA =
            new OAuth2Error("invalid_token", "La cuenta del token no existe o fue desactivada.", null);

    private final UsuarioRepository usuarios;

    public ValidadorUsuarioActivo(UsuarioRepository usuarios) {
        this.usuarios = usuarios;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt token) {
        Long id;
        try {
            id = Long.valueOf(token.getSubject());
        } catch (NumberFormatException | NullPointerException e) {
            return OAuth2TokenValidatorResult.failure(CUENTA_INACTIVA);
        }
        boolean activa = usuarios.findById(id).map(Usuario::isActivo).orElse(false);
        return activa ? OAuth2TokenValidatorResult.success() : OAuth2TokenValidatorResult.failure(CUENTA_INACTIVA);
    }
}
