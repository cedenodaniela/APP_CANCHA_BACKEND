-- V6: reservas y bloques reservados (RF-07).
-- Las horas van en minutos desde las 00:00 (0 a 1440), como en V5.

CREATE TABLE reserva (
    id                BIGSERIAL     PRIMARY KEY,
    cliente_id        BIGINT        NOT NULL,
    cancha_id         BIGINT        NOT NULL,
    fecha             DATE          NOT NULL,
    inicio_minutos    INTEGER       NOT NULL,
    fin_minutos       INTEGER       NOT NULL,
    metodo_pago       VARCHAR(20)   NOT NULL,
    total             NUMERIC(8, 2) NOT NULL,
    estado            VARCHAR(30)   NOT NULL,
    fecha_creacion    TIMESTAMP     NOT NULL,
    vence_comprobante TIMESTAMP,
    motivo_rechazo    VARCHAR(300),
    CONSTRAINT fk_reserva_cliente FOREIGN KEY (cliente_id) REFERENCES usuario (id),
    CONSTRAINT fk_reserva_cancha FOREIGN KEY (cancha_id) REFERENCES cancha (id),
    -- RN-01: bloques de 30 minutos y al menos 1 hora.
    CONSTRAINT ck_reserva_horas CHECK (inicio_minutos >= 0 AND fin_minutos <= 1440
        AND inicio_minutos % 30 = 0 AND fin_minutos % 30 = 0 AND fin_minutos - inicio_minutos >= 60),
    CONSTRAINT ck_reserva_total CHECK (total > 0),
    CONSTRAINT ck_reserva_metodo CHECK (metodo_pago IN ('TRANSFERENCIA', 'EFECTIVO', 'SALDO_FAVOR')),
    CONSTRAINT ck_reserva_estado CHECK (estado IN ('PENDIENTE_COMPROBANTE', 'EN_VERIFICACION', 'CONFIRMADA',
        'PAGADA', 'COMPLETADA', 'EXPIRADA', 'RECHAZADA', 'NO_ASISTIO', 'CANCELADA'))
);

CREATE INDEX ix_reserva_cliente ON reserva (cliente_id);
CREATE INDEX ix_reserva_cancha_fecha ON reserva (cancha_id, fecha);
CREATE INDEX ix_reserva_estado ON reserva (estado);

-- Un registro por cada bloque de 30 minutos de la reserva. «activo» es verdadero mientras la
-- reserva ocupa el horario (PENDIENTE_COMPROBANTE, EN_VERIFICACION, CONFIRMADA o PAGADA) y pasa a
-- falso cuando lo libera (expira, se rechaza, se cancela…).
CREATE TABLE bloque_reservado (
    id         BIGSERIAL PRIMARY KEY,
    reserva_id BIGINT    NOT NULL,
    cancha_id  BIGINT    NOT NULL,
    fecha      DATE      NOT NULL,
    minuto     INTEGER   NOT NULL,
    activo     BOOLEAN   NOT NULL DEFAULT TRUE,
    CONSTRAINT fk_bloque_reserva FOREIGN KEY (reserva_id) REFERENCES reserva (id) ON DELETE CASCADE,
    CONSTRAINT fk_bloque_cancha FOREIGN KEY (cancha_id) REFERENCES cancha (id),
    CONSTRAINT ck_bloque_minuto CHECK (minuto >= 0 AND minuto < 1440 AND minuto % 30 = 0),
    CONSTRAINT uq_bloque_de_reserva UNIQUE (reserva_id, minuto)
);

-- RN-04: un bloque de una cancha pertenece como máximo a una reserva activa. La base de datos lo
-- garantiza aunque dos solicitudes lleguen a la vez y pasen las dos la validación del caso de uso.
CREATE UNIQUE INDEX ux_bloque_reservado_activo ON bloque_reservado (cancha_id, fecha, minuto) WHERE activo;
