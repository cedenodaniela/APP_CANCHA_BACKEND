-- V14: historial de comprobantes del administrador (RF-09).
--
-- Cada comprobante guarda cómo terminó su revisión (APROBADO o RECHAZADO), cuándo y qué administrador la
-- hizo. Un comprobante sin resultado está por revisar. Así el historial no depende del estado actual de la
-- reserva, que después puede pasar a COMPLETADA o CANCELADA.
ALTER TABLE comprobante ADD COLUMN resultado VARCHAR(10);
ALTER TABLE comprobante ADD COLUMN fecha_revision TIMESTAMP;
ALTER TABLE comprobante ADD COLUMN revisado_por BIGINT;
ALTER TABLE comprobante ADD CONSTRAINT fk_comprobante_revisor FOREIGN KEY (revisado_por) REFERENCES usuario (id);
ALTER TABLE comprobante ADD CONSTRAINT ck_comprobante_resultado CHECK (resultado IN ('APROBADO', 'RECHAZADO'));

-- Los comprobantes revisados antes de V14: el resultado sale del estado de la reserva. Una reserva en
-- verificación no se puede cancelar (RN-11) ni expirar, así que si ya no está en verificación, fue
-- aprobada, salvo que esté RECHAZADA. No se sabe cuándo ni quién: esas columnas quedan vacías.
UPDATE comprobante c
   SET resultado = CASE WHEN r.estado = 'RECHAZADA' THEN 'RECHAZADO' ELSE 'APROBADO' END
  FROM reserva r
 WHERE r.id = c.reserva_id AND r.estado <> 'EN_VERIFICACION';

-- El historial se lista del más reciente al más antiguo.
CREATE INDEX ix_comprobante_subida ON comprobante (fecha_subida DESC);
