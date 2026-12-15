package com.canchapp.shared.infrastructure.salud;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Chequeo de salud para la plataforma donde se despliega (RNF-08): responde 200 si el backend está
 * arriba y la base de datos contesta, y 503 si no, para que la plataforma lo reinicie o no le mande
 * tráfico. Es público y no expone datos. Vive fuera de {@code /api/v1}: no es parte del contrato.
 */
@RestController
public class SaludController {

    public static final String RUTA = "/salud";

    private final JdbcTemplate jdbc;

    public SaludController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping(RUTA)
    public ResponseEntity<Map<String, String>> salud() {
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            return ResponseEntity.ok(Map.of("estado", "ok"));
        } catch (RuntimeException e) {
            return ResponseEntity.status(503).body(Map.of("estado", "sin base de datos"));
        }
    }
}
