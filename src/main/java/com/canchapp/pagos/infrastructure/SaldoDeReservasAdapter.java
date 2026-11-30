package com.canchapp.pagos.infrastructure;

import com.canchapp.pagos.domain.SaldoRepository;
import com.canchapp.pagos.domain.TipoMovimientoSaldo;
import com.canchapp.reservas.domain.Reserva;
import com.canchapp.reservas.domain.SaldoDeReservas;
import com.canchapp.reservas.domain.SaldoInsuficienteException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;

/** El saldo a favor ({@code pagos}) visto desde el módulo de reservas (RF-11). */
@Component
public class SaldoDeReservasAdapter implements SaldoDeReservas {

    private final SaldoRepository saldos;

    public SaldoDeReservasAdapter(SaldoRepository saldos) {
        this.saldos = saldos;
    }

    @Override
    public BigDecimal disponible(Long clienteId) {
        return saldos.saldoDe(clienteId);
    }

    @Override
    public void usar(Long clienteId, Long reservaId, BigDecimal monto, Instant ahora) {
        if (!saldos.debitar(clienteId, reservaId, monto, ahora)) {
            throw new SaldoInsuficienteException();
        }
    }

    @Override
    public void devolverUsado(Reserva reserva, Instant ahora) {
        if (reserva.getSaldoAplicado().signum() > 0) {
            saldos.acreditar(reserva.getClienteId(), reserva.getId(), TipoMovimientoSaldo.DEVOLUCION,
                    reserva.getSaldoAplicado(), ahora);
        }
    }
}
