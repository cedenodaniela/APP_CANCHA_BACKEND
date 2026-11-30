-- V8: avisos al cliente y bloqueo optimista de la reserva (RF-09).

-- Bloqueo optimista: cada cambio de una reserva sube su versión. Si dos administradores revisan el
-- mismo comprobante a la vez, el segundo cambio se rechaza en lugar de pisar al primero.
ALTER TABLE reserva ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- Avisos para el cliente (pago aprobado, comprobante rechazado; luego los de RF-13). Hasta RF-16 solo
-- se guardan; con RF-16 además se envían por push con Firebase Cloud Messaging.
CREATE TABLE aviso (
    id             BIGSERIAL    PRIMARY KEY,
    usuario_id     BIGINT       NOT NULL,
    reserva_id     BIGINT,
    tipo           VARCHAR(40)  NOT NULL,
    titulo         VARCHAR(100) NOT NULL,
    mensaje        VARCHAR(500) NOT NULL,
    fecha_creacion TIMESTAMP    NOT NULL,
    leido          BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_aviso_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id),
    CONSTRAINT fk_aviso_reserva FOREIGN KEY (reserva_id) REFERENCES reserva (id) ON DELETE SET NULL
);

CREATE INDEX ix_aviso_usuario ON aviso (usuario_id, fecha_creacion DESC);
