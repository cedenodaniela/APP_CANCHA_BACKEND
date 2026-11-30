package com.canchapp.pagos.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.pagos.domain.Comprobante;
import com.canchapp.pagos.domain.ComprobanteRepository;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Bandeja de comprobantes por verificar (RF-09): las reservas {@code EN_VERIFICACION}, de la que
 * espera hace más tiempo a la más reciente, con lo que el administrador necesita para compararlas
 * con el pago recibido.
 */
public class ListarComprobantesPendientesUseCase {

    /**
     * Un comprobante por revisar. {@code total} es el total de la reserva (RN-03) y
     * {@code montoEsperado} lo que debió transferir el cliente: el total menos el saldo aplicado (RF-11).
     *
     * @param cancelacionSolicitada el cliente quiso cancelar mientras esperaba (RN-11): revisar primero
     */
    public record ComprobantePendiente(Long reservaId, String cliente, String telefono, Long canchaId, String cancha,
                                       LocalDate fecha, int minutoInicio, int minutoFin, BigDecimal total,
                                       Instant subidoEn, boolean cancelacionSolicitada, BigDecimal montoEsperado) {
    }

    private final ReservaRepository reservas;
    private final ComprobanteRepository comprobantes;
    private final UsuarioRepository usuarios;
    private final CanchaRepository canchas;

    public ListarComprobantesPendientesUseCase(ReservaRepository reservas, ComprobanteRepository comprobantes,
                                               UsuarioRepository usuarios, CanchaRepository canchas) {
        this.reservas = reservas;
        this.comprobantes = comprobantes;
        this.usuarios = usuarios;
        this.canchas = canchas;
    }

    public List<ComprobantePendiente> ejecutar() {
        Map<Long, String> nombresCanchas = canchas.findAll().stream()
                .collect(Collectors.toMap(Cancha::getId, Cancha::getNombre, (a, b) -> a));
        return reservas.buscarEnVerificacion().stream()
                .map(r -> pendiente(r, comprobantes.buscarPorReserva(r.getId()), nombresCanchas))
                // Primero los que el cliente quiso cancelar (RN-11); después, del que espera más al más reciente.
                .sorted(Comparator.comparing((ComprobantePendiente c) -> !c.cancelacionSolicitada())
                        .thenComparing(ComprobantePendiente::subidoEn, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    private ComprobantePendiente pendiente(Reserva r, Optional<Comprobante> comprobante, Map<Long, String> canchasPorId) {
        Optional<Usuario> cliente = usuarios.findById(r.getClienteId());
        return new ComprobantePendiente(r.getId(),
                cliente.map(u -> (u.getNombre() + " " + u.getApellido()).trim()).orElse(""),
                cliente.map(Usuario::getTelefono).orElse(null),
                r.getCanchaId(), canchasPorId.getOrDefault(r.getCanchaId(), ""),
                r.getFecha(), r.getMinutoInicio(), r.getMinutoFin(), r.getTotal(),
                comprobante.map(Comprobante::subidoEn).orElse(null), r.isCancelacionSolicitada(), r.montoAPagar());
    }
}
