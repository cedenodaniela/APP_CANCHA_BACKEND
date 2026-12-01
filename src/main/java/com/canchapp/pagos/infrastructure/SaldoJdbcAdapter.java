package com.canchapp.pagos.infrastructure;

import com.canchapp.pagos.domain.MovimientoSaldo;
import com.canchapp.pagos.domain.SaldoRepository;
import com.canchapp.pagos.domain.TipoMovimientoSaldo;
import com.canchapp.shared.infrastructure.ConfiguracionTiempo;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Saldo a favor en las tablas {@code saldo_cliente} y {@code movimiento_saldo} (V10).
 * <p>
 * Se usa SQL directo porque el cambio de saldo debe ser una sola sentencia atómica
 * ({@code saldo = saldo + monto}): así dos operaciones simultáneas no pierden ninguna, y el
 * {@code CHECK (saldo >= 0)} de la tabla impide que quede negativo (RN-10).
 */
@Repository
public class SaldoJdbcAdapter implements SaldoRepository {

    private final JdbcTemplate jdbc;

    public SaldoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public BigDecimal saldoDe(Long clienteId) {
        List<BigDecimal> saldo = jdbc.queryForList("SELECT saldo FROM saldo_cliente WHERE cliente_id = ?",
                BigDecimal.class, clienteId);
        return saldo.isEmpty() ? BigDecimal.ZERO.setScale(2) : saldo.get(0);
    }

    @Override
    @Transactional
    public BigDecimal acreditar(Long clienteId, Long reservaId, TipoMovimientoSaldo tipo, BigDecimal monto, Instant ahora) {
        if (!tipo.suma()) {
            throw new IllegalArgumentException("acreditar solo acepta movimientos que suman: " + tipo);
        }
        Timestamp momento = Timestamp.valueOf(LocalDateTime.ofInstant(ahora, ConfiguracionTiempo.ZONA_COMPLEJO));
        BigDecimal nuevo = jdbc.queryForObject("""
                INSERT INTO saldo_cliente (cliente_id, saldo, fecha_actualizacion) VALUES (?, ?, ?)
                ON CONFLICT (cliente_id) DO UPDATE
                    SET saldo = saldo_cliente.saldo + EXCLUDED.saldo, fecha_actualizacion = EXCLUDED.fecha_actualizacion
                RETURNING saldo""", BigDecimal.class, clienteId, monto, momento);
        jdbc.update("INSERT INTO movimiento_saldo (cliente_id, reserva_id, tipo, monto, fecha) VALUES (?, ?, ?, ?, ?)",
                clienteId, reservaId, tipo.name(), monto, momento);
        return nuevo;
    }

    /** Una sola sentencia condicionada: si dos reservas lo usan a la vez, la segunda no lo encuentra. */
    @Override
    @Transactional
    public boolean debitar(Long clienteId, Long reservaId, BigDecimal monto, Instant ahora) {
        Timestamp momento = Timestamp.valueOf(LocalDateTime.ofInstant(ahora, ConfiguracionTiempo.ZONA_COMPLEJO));
        int filas = jdbc.update("""
                UPDATE saldo_cliente SET saldo = saldo - ?, fecha_actualizacion = ?
                WHERE cliente_id = ? AND saldo >= ?""", monto, momento, clienteId, monto);
        if (filas == 0) {
            return false;
        }
        jdbc.update("INSERT INTO movimiento_saldo (cliente_id, reserva_id, tipo, monto, fecha) VALUES (?, ?, ?, ?, ?)",
                clienteId, reservaId, TipoMovimientoSaldo.USO.name(), monto, momento);
        return true;
    }

    @Override
    public BigDecimal totalPorReservas(TipoMovimientoSaldo tipo, List<Long> reservaIds) {
        if (reservaIds.isEmpty()) {
            return BigDecimal.ZERO.setScale(2);
        }
        String marcas = String.join(", ", Collections.nCopies(reservaIds.size(), "?"));
        List<Object> parametros = new ArrayList<>();
        parametros.add(tipo.name());
        parametros.addAll(reservaIds);
        BigDecimal total = jdbc.queryForObject("SELECT COALESCE(SUM(monto), 0) FROM movimiento_saldo WHERE tipo = ? AND reserva_id IN ("
                + marcas + ")", BigDecimal.class, parametros.toArray());
        return total.setScale(2);
    }

    @Override
    public List<MovimientoSaldo> ultimosMovimientos(Long clienteId, int cuantos) {
        return jdbc.query("""
                SELECT id, cliente_id, reserva_id, tipo, monto, fecha FROM movimiento_saldo
                WHERE cliente_id = ? ORDER BY fecha DESC, id DESC LIMIT ?""",
                (fila, n) -> new MovimientoSaldo(fila.getLong("id"), fila.getLong("cliente_id"),
                        (Long) fila.getObject("reserva_id", Long.class),
                        TipoMovimientoSaldo.valueOf(fila.getString("tipo")), fila.getBigDecimal("monto"),
                        fila.getTimestamp("fecha").toLocalDateTime().atZone(ConfiguracionTiempo.ZONA_COMPLEJO).toInstant()),
                clienteId, cuantos);
    }
}
