package com.canchapp.notificaciones.infrastructure;

import com.canchapp.notificaciones.domain.Aviso;
import com.canchapp.notificaciones.domain.AvisoRepository;
import com.canchapp.notificaciones.domain.TipoAviso;
import com.canchapp.shared.infrastructure.ConfiguracionTiempo;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Consulta de los avisos guardados en la tabla {@code aviso} (V8) para la pantalla «Avisos» (RF-16).
 * Cada consulta filtra por usuario: nadie ve ni marca avisos de otro.
 */
@Repository
public class AvisoJdbcAdapter implements AvisoRepository {

    private final JdbcTemplate jdbc;

    public AvisoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<AvisoGuardado> delUsuario(Long usuarioId, int pagina, int tamano) {
        return jdbc.query("""
                        SELECT id, usuario_id, reserva_id, tipo, titulo, mensaje, fecha_creacion, leido
                        FROM aviso WHERE usuario_id = ?
                        ORDER BY fecha_creacion DESC, id DESC
                        LIMIT ? OFFSET ?""",
                (rs, i) -> new AvisoGuardado(rs.getLong("id"),
                        new Aviso(rs.getLong("usuario_id"), (Long) rs.getObject("reserva_id", Long.class),
                                TipoAviso.valueOf(rs.getString("tipo")), rs.getString("titulo"), rs.getString("mensaje"),
                                rs.getTimestamp("fecha_creacion").toLocalDateTime()
                                        .atZone(ConfiguracionTiempo.ZONA_COMPLEJO).toInstant()),
                        rs.getBoolean("leido")),
                usuarioId, tamano, (long) pagina * tamano);
    }

    @Override
    public long contarDelUsuario(Long usuarioId) {
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM aviso WHERE usuario_id = ?", Long.class, usuarioId);
        return total == null ? 0 : total;
    }

    @Override
    public long contarNoLeidos(Long usuarioId) {
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM aviso WHERE usuario_id = ? AND leido = FALSE",
                Long.class, usuarioId);
        return total == null ? 0 : total;
    }

    @Override
    public boolean marcarLeido(Long avisoId, Long usuarioId) {
        // Si ya estaba leído, igual existe y es suyo: cuenta como hecho.
        return jdbc.update("UPDATE aviso SET leido = TRUE WHERE id = ? AND usuario_id = ?", avisoId, usuarioId) > 0;
    }

    @Override
    public int marcarTodosLeidos(Long usuarioId) {
        return jdbc.update("UPDATE aviso SET leido = TRUE WHERE usuario_id = ? AND leido = FALSE", usuarioId);
    }
}
