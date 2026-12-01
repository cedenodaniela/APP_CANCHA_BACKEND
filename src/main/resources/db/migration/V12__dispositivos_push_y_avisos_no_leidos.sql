-- V12: notificaciones push con Firebase Cloud Messaging (RF-16).

-- Cada celular con la app abierta registra su token de FCM. Un usuario puede tener varios celulares y
-- un token pertenece a un solo usuario: si otra persona inicia sesión en el mismo celular, el token
-- pasa a esa persona. Si FCM responde que el token ya no sirve, se borra.
CREATE TABLE dispositivo (
    id                  BIGSERIAL    PRIMARY KEY,
    usuario_id          BIGINT       NOT NULL,
    token               VARCHAR(512) NOT NULL,
    fecha_actualizacion TIMESTAMP    NOT NULL,
    CONSTRAINT fk_dispositivo_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id) ON DELETE CASCADE,
    CONSTRAINT ux_dispositivo_token UNIQUE (token)
);

CREATE INDEX ix_dispositivo_usuario ON dispositivo (usuario_id);

-- La pantalla «Avisos» y la insignia cuentan los no leídos de cada usuario.
CREATE INDEX ix_aviso_usuario_no_leido ON aviso (usuario_id) WHERE leido = FALSE;
