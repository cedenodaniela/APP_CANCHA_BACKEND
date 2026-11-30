-- V7: comprobantes de transferencia (RF-08).
-- La imagen no se guarda aquí: clave_imagen apunta al WebP del almacenamiento de imágenes, que solo
-- se sirve por un endpoint autenticado al dueño de la reserva y al administrador (RNF-03).
-- Una reserva tiene como máximo un comprobante: al subirlo pasa a EN_VERIFICACION y, si se rechaza,
-- queda RECHAZADA (RN-06) y el cliente reserva de nuevo.

CREATE TABLE comprobante (
    id           BIGSERIAL    PRIMARY KEY,
    reserva_id   BIGINT       NOT NULL,
    clave_imagen VARCHAR(100) NOT NULL,
    fecha_subida TIMESTAMP    NOT NULL,
    CONSTRAINT fk_comprobante_reserva FOREIGN KEY (reserva_id) REFERENCES reserva (id) ON DELETE CASCADE,
    CONSTRAINT uq_comprobante_reserva UNIQUE (reserva_id)
);
