package com.canchapp.notificaciones.domain;

import java.util.List;

/** Consulta y marca como leídos los avisos guardados de un usuario (RF-16). */
public interface AvisoRepository {

    /** Un aviso guardado, con su identificador y si ya se leyó. */
    record AvisoGuardado(Long id, Aviso aviso, boolean leido) {
    }

    /** Los avisos del usuario, del más nuevo al más viejo. */
    List<AvisoGuardado> delUsuario(Long usuarioId, int pagina, int tamano);

    long contarDelUsuario(Long usuarioId);

    long contarNoLeidos(Long usuarioId);

    /** @return {@code false} si el aviso no existe o es de otro usuario */
    boolean marcarLeido(Long avisoId, Long usuarioId);

    /** @return cuántos avisos se marcaron */
    int marcarTodosLeidos(Long usuarioId);
}
