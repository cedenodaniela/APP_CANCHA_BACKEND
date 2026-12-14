-- DERCAS 0.8 · Una reserva en efectivo cuyo horario terminó sin pago ni inasistencia pasa a POR_CERRAR
-- y el administrador la cierra (RF-10, RF-13).
ALTER TABLE reserva DROP CONSTRAINT ck_reserva_estado;
ALTER TABLE reserva ADD CONSTRAINT ck_reserva_estado CHECK (estado IN ('PENDIENTE_COMPROBANTE', 'EN_VERIFICACION',
    'CONFIRMADA', 'POR_CERRAR', 'PAGADA', 'COMPLETADA', 'EXPIRADA', 'RECHAZADA', 'NO_ASISTIO', 'CANCELADA'));
