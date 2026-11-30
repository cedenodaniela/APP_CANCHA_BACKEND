package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.configuracion.domain.Complejo;
import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaNoEncontradaException;
import com.canchapp.reservas.domain.ReservaRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Consulta de reservas para pagar por transferencia (RF-08).
 * <p>
 * {@link #detalle} devuelve una reserva con lo que la pantalla de pago necesita: el nombre de la
 * cancha y los datos bancarios del complejo (RF-03). {@link #enCurso} devuelve las reservas del
 * cliente que todavía esperan su comprobante, para que pueda volver a pagarlas si cerró la app.
 * <p>
 * Una reserva cuyo plazo para el comprobante ya pasó se expira al consultarla (RN-05): así el
 * cliente nunca ve un contador en negativo. La tarea programada de RF-13 hará lo mismo cada minuto;
 * expirar es idempotente, así que las dos no chocan.
 *
 * @see "RN-05 · minutos para subir el comprobante"
 */
public class ConsultarReservasUseCase {

    /** Una reserva con el nombre de su cancha y los datos bancarios para transferir. */
    public record ReservaDetalle(Reserva reserva, String cancha, Complejo complejo) {
    }

    private final ReservaRepository reservas;
    private final CanchaRepository canchas;
    private final ConfiguracionRepository configuracion;
    private final Clock reloj;

    public ConsultarReservasUseCase(ReservaRepository reservas, CanchaRepository canchas,
                                    ConfiguracionRepository configuracion, Clock reloj) {
        this.reservas = reservas;
        this.canchas = canchas;
        this.configuracion = configuracion;
        this.reloj = reloj;
    }

    /**
     * @param usuarioId     quien la pide
     * @param administrador el administrador ve cualquier reserva; el cliente, solo las suyas
     * @throws ReservaNoEncontradaException si no existe o es de otro cliente
     */
    public ReservaDetalle detalle(Long id, Long usuarioId, boolean administrador) {
        Reserva reserva = reservas.buscar(id)
                .filter(r -> administrador || Objects.equals(r.getClienteId(), usuarioId))
                .orElseThrow(ReservaNoEncontradaException::new);
        return conDatos(alDia(reserva, reloj.instant()));
    }

    /** Las reservas del cliente que todavía pueden recibir su comprobante, de la más urgente a la menos. */
    public List<ReservaDetalle> enCurso(Long clienteId) {
        Instant ahora = reloj.instant();
        return reservas.buscarPendientesDeComprobante(clienteId).stream()
                .map(r -> alDia(r, ahora))
                // Las que acaban de expirar ya no ocupan el horario: no se muestran.
                .filter(Reserva::bloqueaHorario)
                .map(this::conDatos)
                .toList();
    }

    /** Si el plazo del comprobante ya pasó, la reserva se expira y se guarda antes de mostrarla (RN-05). */
    private Reserva alDia(Reserva reserva, Instant ahora) {
        return reserva.plazoComprobanteVencido(ahora) ? reservas.guardar(reserva.expirar(ahora)) : reserva;
    }

    private ReservaDetalle conDatos(Reserva reserva) {
        String cancha = canchas.findById(reserva.getCanchaId()).map(Cancha::getNombre).orElse("");
        return new ReservaDetalle(reserva, cancha, configuracion.obtener().complejo());
    }
}
