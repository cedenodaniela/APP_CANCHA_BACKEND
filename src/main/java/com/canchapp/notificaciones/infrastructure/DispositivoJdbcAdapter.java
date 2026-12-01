package com.canchapp.notificaciones.infrastructure;

import com.canchapp.notificaciones.domain.DispositivoRepository;
import com.canchapp.shared.infrastructure.ConfiguracionTiempo;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/** Tokens FCM en la tabla {@code dispositivo} (V12, RF-16). */
@Repository
public class DispositivoJdbcAdapter implements DispositivoRepository {

    private final JdbcTemplate jdbc;

    public DispositivoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Una sola sentencia: si el token ya existía (de este u otro usuario), pasa a este usuario. */
    @Override
    public void registrar(Long usuarioId, String token, Instant ahora) {
        jdbc.update("""
                        INSERT INTO dispositivo (usuario_id, token, fecha_actualizacion) VALUES (?, ?, ?)
                        ON CONFLICT (token) DO UPDATE
                            SET usuario_id = EXCLUDED.usuario_id, fecha_actualizacion = EXCLUDED.fecha_actualizacion""",
                usuarioId, token, Timestamp.valueOf(LocalDateTime.ofInstant(ahora, ConfiguracionTiempo.ZONA_COMPLEJO)));
    }

    @Override
    public void eliminar(Long usuarioId, String token) {
        jdbc.update("DELETE FROM dispositivo WHERE usuario_id = ? AND token = ?", usuarioId, token);
    }

    @Override
    public void eliminarTokens(Collection<String> tokens) {
        if (tokens.isEmpty()) {
            return;
        }
        jdbc.batchUpdate("DELETE FROM dispositivo WHERE token = ?",
                tokens.stream().map(t -> new Object[]{t}).toList());
    }

    @Override
    public List<String> tokensDe(Long usuarioId) {
        return jdbc.queryForList("SELECT token FROM dispositivo WHERE usuario_id = ? ORDER BY fecha_actualizacion DESC",
                String.class, usuarioId);
    }
}
