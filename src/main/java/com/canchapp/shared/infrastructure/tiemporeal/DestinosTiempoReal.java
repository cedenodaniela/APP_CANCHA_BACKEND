package com.canchapp.shared.infrastructure.tiemporeal;

/**
 * Destinos STOMP del tiempo real (RNF-14). Son el contrato con el panel web y la app: si uno cambia,
 * hay que cambiarlo también en los dos clientes.
 * <ul>
 *   <li>{@link #DISPONIBILIDAD}: cualquier usuario con sesión. Solo dice qué cancha y qué día cambiaron,
 *       sin datos del cliente, para que la grilla de horarios se recargue. Lo producen las reservas y los
 *       bloqueos; un bloqueo de todo el complejo llega con {@code canchaId} en {@code null}.</li>
 *   <li>{@link #ADMINISTRACION_RESERVAS}: solo administradores. Una reserva se creó o cambió de estado
 *       (también al subir, aprobar o rechazar su comprobante).</li>
 *   <li>{@link #RESERVAS_PROPIAS}: cada cliente recibe solo los cambios de sus propias reservas. El
 *       cliente se suscribe a {@code /user/queue/reservas}.</li>
 * </ul>
 */
public final class DestinosTiempoReal {

    /** Punto de conexión del WebSocket. */
    public static final String ENDPOINT = "/ws";

    public static final String DISPONIBILIDAD = "/topic/disponibilidad";

    /** Prefijo de los destinos que solo puede escuchar un administrador. */
    public static final String PREFIJO_ADMINISTRACION = "/topic/administracion/";

    public static final String ADMINISTRACION_RESERVAS = PREFIJO_ADMINISTRACION + "reservas";

    /** Destino de usuario: se envía con {@code convertAndSendToUser}. */
    public static final String RESERVAS_PROPIAS = "/queue/reservas";

    /** Lo que el cliente escribe al suscribirse a {@link #RESERVAS_PROPIAS}. */
    public static final String SUSCRIPCION_RESERVAS_PROPIAS = "/user" + RESERVAS_PROPIAS;

    /** Destino de usuario con cada aviso nuevo, para el aviso flotante del panel (RF-16, DERCAS 0.9). */
    public static final String AVISOS_PROPIOS = "/queue/avisos";

    /** Lo que el usuario escribe al suscribirse a {@link #AVISOS_PROPIOS}. */
    public static final String SUSCRIPCION_AVISOS_PROPIOS = "/user" + AVISOS_PROPIOS;

    private DestinosTiempoReal() {
    }
}
