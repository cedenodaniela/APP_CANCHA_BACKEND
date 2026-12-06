package com.canchapp.pagos.infrastructure;

import com.canchapp.pagos.domain.RevisionesComprobante;
import com.canchapp.reservas.domain.EstadoReserva;
import com.canchapp.shared.infrastructure.ConfiguracionTiempo;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;

/**
 * Revisión e historial de comprobantes en la tabla {@code comprobante} (V7 y V14).
 * <p>
 * El historial es una consulta de lectura que junta el comprobante con su reserva, el cliente, la cancha
 * y el administrador que lo revisó, en una sola sentencia y por páginas (RNF-04).
 */
@Repository
public class RevisionesComprobanteJdbcAdapter implements RevisionesComprobante {

    private static final String DESDE = """
            FROM comprobante c
            JOIN reserva r ON r.id = c.reserva_id
            JOIN usuario u ON u.id = r.cliente_id
            JOIN cancha ca ON ca.id = r.cancha_id
            LEFT JOIN usuario a ON a.id = c.revisado_por
            """;

    private final JdbcTemplate jdbc;

    public RevisionesComprobanteJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void registrar(Long reservaId, Resultado resultado, Long administradorId, Instant cuando) {
        jdbc.update("UPDATE comprobante SET resultado = ?, fecha_revision = ?, revisado_por = ? WHERE reserva_id = ?",
                resultado.name(), momento(cuando), administradorId, reservaId);
    }

    @Override
    public Pagina historial(Filtro filtro, int pagina, int tamano) {
        String donde = switch (filtro) {
            case POR_REVISAR -> " WHERE c.resultado IS NULL";
            case APROBADOS -> " WHERE c.resultado = 'APROBADO'";
            case RECHAZADOS -> " WHERE c.resultado = 'RECHAZADO'";
            case TODOS -> "";
        };
        Long total = jdbc.queryForObject("SELECT COUNT(*) " + DESDE + donde, Long.class);
        var comprobantes = jdbc.query("""
                        SELECT r.id AS reserva_id, TRIM(u.nombre || ' ' || u.apellido) AS cliente, u.telefono,
                               ca.nombre AS cancha, r.fecha, r.inicio_minutos, r.fin_minutos, r.total,
                               r.total - r.saldo_aplicado AS monto_esperado, r.estado, c.fecha_subida, c.resultado,
                               c.fecha_revision, TRIM(a.nombre || ' ' || a.apellido) AS revisor, r.motivo_rechazo
                        """ + DESDE + donde + " ORDER BY c.fecha_subida DESC, c.id DESC LIMIT ? OFFSET ?",
                (rs, i) -> new ComprobanteRevisado(
                        rs.getLong("reserva_id"), rs.getString("cliente"), rs.getString("telefono"),
                        rs.getString("cancha"), rs.getDate("fecha").toLocalDate(), rs.getInt("inicio_minutos"),
                        rs.getInt("fin_minutos"), rs.getBigDecimal("total"), rs.getBigDecimal("monto_esperado"),
                        EstadoReserva.valueOf(rs.getString("estado")), instante(rs.getTimestamp("fecha_subida")),
                        rs.getString("resultado") == null ? null : Resultado.valueOf(rs.getString("resultado")),
                        instante(rs.getTimestamp("fecha_revision")), rs.getString("revisor"),
                        rs.getString("motivo_rechazo")),
                tamano, (long) pagina * tamano);
        return new Pagina(comprobantes, pagina, tamano, total == null ? 0 : total);
    }

    private static Timestamp momento(Instant instante) {
        return Timestamp.valueOf(LocalDateTime.ofInstant(instante, ConfiguracionTiempo.ZONA_COMPLEJO));
    }

    private static Instant instante(Timestamp t) {
        return t == null ? null : t.toLocalDateTime().atZone(ConfiguracionTiempo.ZONA_COMPLEJO).toInstant();
    }
}
