-- V10: saldo a favor y cancelación de reservas (RF-12, RF-11).

-- Saldo de cada cliente. RN-10: nunca es negativo; la base de datos lo garantiza aunque dos
-- operaciones lleguen a la vez.
CREATE TABLE saldo_cliente (
    cliente_id          BIGINT         PRIMARY KEY,
    saldo               NUMERIC(10, 2) NOT NULL DEFAULT 0,
    fecha_actualizacion TIMESTAMP      NOT NULL,
    CONSTRAINT fk_saldo_cliente FOREIGN KEY (cliente_id) REFERENCES usuario (id),
    CONSTRAINT ck_saldo_no_negativo CHECK (saldo >= 0)
);

-- Cada crédito o uso del saldo, con la reserva que lo originó. El monto siempre es positivo; el tipo
-- dice si suma (CANCELACION, DEVOLUCION) o resta (USO).
CREATE TABLE movimiento_saldo (
    id         BIGSERIAL      PRIMARY KEY,
    cliente_id BIGINT         NOT NULL,
    reserva_id BIGINT,
    tipo       VARCHAR(20)    NOT NULL,
    monto      NUMERIC(10, 2) NOT NULL,
    fecha      TIMESTAMP      NOT NULL,
    CONSTRAINT fk_movimiento_cliente FOREIGN KEY (cliente_id) REFERENCES usuario (id),
    CONSTRAINT fk_movimiento_reserva FOREIGN KEY (reserva_id) REFERENCES reserva (id) ON DELETE SET NULL,
    CONSTRAINT ck_movimiento_tipo CHECK (tipo IN ('CANCELACION', 'USO', 'DEVOLUCION')),
    CONSTRAINT ck_movimiento_monto CHECK (monto > 0)
);

CREATE INDEX ix_movimiento_cliente_fecha ON movimiento_saldo (cliente_id, fecha DESC);

-- RN-11: el cliente intentó cancelar mientras el comprobante estaba en verificación. La reserva no se
-- cancela; la marca le pide al administrador que la revise primero.
ALTER TABLE reserva ADD COLUMN cancelacion_solicitada BOOLEAN NOT NULL DEFAULT FALSE;
