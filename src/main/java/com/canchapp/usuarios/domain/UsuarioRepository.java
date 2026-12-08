package com.canchapp.usuarios.domain;

import java.util.List;
import java.util.Optional;

/**
 * Puerto de persistencia de {@link Usuario}. La implementación JPA vive en infraestructura.
 * <p>
 * Guarda el usuario tal como llega: <b>no</b> codifica contraseñas (ver {@link CodificadorContrasena}).
 */
public interface UsuarioRepository {

    /** Busca por correo ya normalizado (ver {@link Usuario#normalizarCorreo(String)}). */
    Optional<Usuario> findByEmail(String email);

    boolean existsByEmail(String email);

    /** Indica si ya existe al menos una cuenta con el rol dado (se usa para sembrar el primer administrador). */
    boolean existsByRol(Rol rol);

    Optional<Usuario> findById(Long id);

    /** Las cuentas de administrador activas, para avisarles (RN-11). */
    List<Usuario> findAdministradoresActivos();

    /** Todas las cuentas de administrador, activas o no, para la lista del panel (RF-22). */
    List<Usuario> findAdministradores();

    /**
     * Las cuentas de administrador activas, <b>bloqueadas</b> hasta que termine la transacción.
     * <p>
     * Si dos administradores se desactivan entre sí al mismo tiempo, el segundo espera al primero
     * y ve la cuenta ya desactivada: así nunca quedan los dos fuera (RF-22).
     */
    List<Usuario> bloquearAdministradoresActivos();

    /** Inserta o actualiza y devuelve el usuario con su id. */
    Usuario save(Usuario usuario);
  
}
