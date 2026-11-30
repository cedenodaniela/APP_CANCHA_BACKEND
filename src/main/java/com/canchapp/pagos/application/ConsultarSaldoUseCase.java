package com.canchapp.pagos.application;

import com.canchapp.pagos.domain.MovimientoSaldo;
import com.canchapp.pagos.domain.SaldoRepository;

import java.math.BigDecimal;
import java.util.List;

/** El saldo a favor de un cliente y sus últimos movimientos (RF-11, RF-12, pantalla 5). */
public class ConsultarSaldoUseCase {

    /** Cuántos movimientos se muestran: los recientes bastan para entender de dónde viene el saldo. */
    public static final int MOVIMIENTOS = 20;

    public record Saldo(BigDecimal saldo, List<MovimientoSaldo> movimientos) {
    }

    private final SaldoRepository saldos;

    public ConsultarSaldoUseCase(SaldoRepository saldos) {
        this.saldos = saldos;
    }

    public Saldo ejecutar(Long clienteId) {
        return new Saldo(saldos.saldoDe(clienteId), saldos.ultimosMovimientos(clienteId, MOVIMIENTOS));
    }
}
