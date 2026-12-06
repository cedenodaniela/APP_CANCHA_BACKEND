package com.canchapp.pagos.application;

import com.canchapp.pagos.domain.RevisionesComprobante;
import com.canchapp.pagos.domain.RevisionesComprobante.Filtro;
import com.canchapp.pagos.domain.RevisionesComprobante.Pagina;
import com.canchapp.reservas.domain.ReservaInvalidaException;

/**
 * Historial de comprobantes del administrador (RF-09): los que están por revisar, los aprobados y los
 * rechazados, del más reciente al más antiguo y por páginas, para no cargar la lista completa.
 */
public class ConsultarHistorialComprobantesUseCase {

    /** Una página no trae más que esto. */
    public static final int TAMANO_MAXIMO = 50;

    private final RevisionesComprobante revisiones;

    public ConsultarHistorialComprobantesUseCase(RevisionesComprobante revisiones) {
        this.revisiones = revisiones;
    }

    /**
     * @param filtro {@code null} para todos
     * @throws ReservaInvalidaException si la página es negativa o el tamaño no va de 1 a {@link #TAMANO_MAXIMO}
     */
    public Pagina ejecutar(Filtro filtro, int pagina, int tamano) {
        if (pagina < 0) {
            throw ReservaInvalidaException.datos("La página no puede ser negativa.");
        }
        if (tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw ReservaInvalidaException.datos("El tamaño de página va de 1 a " + TAMANO_MAXIMO + ".");
        }
        return revisiones.historial(filtro == null ? Filtro.TODOS : filtro, pagina, tamano);
    }
}
