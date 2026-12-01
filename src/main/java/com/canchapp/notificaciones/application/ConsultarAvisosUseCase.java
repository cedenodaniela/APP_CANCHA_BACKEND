package com.canchapp.notificaciones.application;

import com.canchapp.notificaciones.domain.AvisoRepository;
import com.canchapp.notificaciones.domain.AvisoRepository.AvisoGuardado;
import com.canchapp.notificaciones.domain.AvisoNoEncontradoException;
import com.canchapp.notificaciones.domain.NotificacionInvalidaException;

import java.util.List;

/**
 * Pantalla «Avisos» (RF-16): los avisos guardados del usuario, del más nuevo al más viejo, y marcarlos
 * como leídos. Sirve igual al cliente y al administrador: cada uno ve solo los suyos.
 */
public class ConsultarAvisosUseCase {

    /** Una página no trae más que esto, para no cargar la lista completa. */
    public static final int TAMANO_MAXIMO = 50;

    /** Una página de avisos, con el total y cuántos faltan por leer (para la insignia). */
    public record PaginaAvisos(List<AvisoGuardado> avisos, int pagina, int tamano, long total, long noLeidos) {
    }

    private final AvisoRepository avisos;

    public ConsultarAvisosUseCase(AvisoRepository avisos) {
        this.avisos = avisos;
    }

    /**
     * @param pagina desde 0
     * @param tamano de 1 a {@link #TAMANO_MAXIMO}
     * @throws NotificacionInvalidaException si la página o el tamaño no sirven
     */
    public PaginaAvisos listar(Long usuarioId, int pagina, int tamano) {
        if (pagina < 0) {
            throw new NotificacionInvalidaException("La página no puede ser negativa.");
        }
        if (tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw new NotificacionInvalidaException("El tamaño de página va de 1 a " + TAMANO_MAXIMO + ".");
        }
        return new PaginaAvisos(avisos.delUsuario(usuarioId, pagina, tamano), pagina, tamano,
                avisos.contarDelUsuario(usuarioId), avisos.contarNoLeidos(usuarioId));
    }

    public long noLeidos(Long usuarioId) {
        return avisos.contarNoLeidos(usuarioId);
    }

    /** @throws AvisoNoEncontradoException si no existe o es de otro usuario */
    public void marcarLeido(Long avisoId, Long usuarioId) {
        if (!avisos.marcarLeido(avisoId, usuarioId)) {
            throw new AvisoNoEncontradoException();
        }
    }

    public int marcarTodosLeidos(Long usuarioId) {
        return avisos.marcarTodosLeidos(usuarioId);
    }
}
