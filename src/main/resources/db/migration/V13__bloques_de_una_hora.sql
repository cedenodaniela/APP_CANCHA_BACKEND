-- V13: las reservas pasan a bloques de 1 hora en punto (RN-01, desde el 03/12/2026).
--
-- Antes eran bloques de 30 minutos. Los datos que no caen en horas enteras se borran: el proyecto está
-- en desarrollo y así lo decidió la autora. Al borrar una reserva se borran con ella sus bloques y su
-- comprobante (ON DELETE CASCADE); sus avisos y movimientos de saldo se conservan sin el enlace
-- (ON DELETE SET NULL), para que el saldo a favor siga cuadrando con sus movimientos.

-- 1. Datos que no caen en horas enteras.
DELETE FROM reserva WHERE inicio_minutos % 60 <> 0 OR fin_minutos % 60 <> 0;
DELETE FROM bloqueo WHERE inicio_minutos % 60 <> 0 OR fin_minutos % 60 <> 0;
DELETE FROM tarifa  WHERE inicio_minutos % 60 <> 0 OR fin_minutos % 60 <> 0;

-- Las reservas que quedan (ya en horas enteras) guardaban un bloque cada 30 minutos: queda uno por hora.
DELETE FROM bloque_reservado WHERE minuto % 60 <> 0;

-- El horario de atención no se puede borrar (hay una fila por día): se ajusta a horas enteras hacia
-- adentro (abre a la hora siguiente, cierra a la hora anterior). Si no queda ninguna hora, el día cierra.
UPDATE horario_atencion
   SET apertura_minutos = ((apertura_minutos + 59) / 60) * 60,
       cierre_minutos   = (cierre_minutos / 60) * 60
 WHERE abierto AND (apertura_minutos % 60 <> 0 OR cierre_minutos % 60 <> 0);
UPDATE horario_atencion
   SET abierto = FALSE, apertura_minutos = NULL, cierre_minutos = NULL
 WHERE abierto AND apertura_minutos >= cierre_minutos;

-- 2. Restricciones nuevas: todo en horas enteras.
ALTER TABLE reserva DROP CONSTRAINT ck_reserva_horas;
ALTER TABLE reserva ADD CONSTRAINT ck_reserva_horas CHECK (inicio_minutos >= 0 AND fin_minutos <= 1440
    AND inicio_minutos % 60 = 0 AND fin_minutos % 60 = 0 AND fin_minutos - inicio_minutos >= 60);

ALTER TABLE bloque_reservado DROP CONSTRAINT ck_bloque_minuto;
ALTER TABLE bloque_reservado ADD CONSTRAINT ck_bloque_minuto CHECK (minuto >= 0 AND minuto < 1440 AND minuto % 60 = 0);

ALTER TABLE tarifa DROP CONSTRAINT ck_tarifa_horas;
ALTER TABLE tarifa ADD CONSTRAINT ck_tarifa_horas CHECK (inicio_minutos >= 0 AND fin_minutos <= 1440
    AND inicio_minutos < fin_minutos AND inicio_minutos % 60 = 0 AND fin_minutos % 60 = 0);

ALTER TABLE bloqueo DROP CONSTRAINT ck_bloqueo_horas;
ALTER TABLE bloqueo ADD CONSTRAINT ck_bloqueo_horas CHECK (inicio_minutos >= 0 AND fin_minutos <= 1440
    AND inicio_minutos < fin_minutos AND inicio_minutos % 60 = 0 AND fin_minutos % 60 = 0);

ALTER TABLE horario_atencion DROP CONSTRAINT ck_horario_horas;
ALTER TABLE horario_atencion ADD CONSTRAINT ck_horario_horas CHECK (
    (abierto AND apertura_minutos IS NOT NULL AND cierre_minutos IS NOT NULL
         AND apertura_minutos >= 0 AND cierre_minutos <= 1440
         AND apertura_minutos < cierre_minutos
         AND apertura_minutos % 60 = 0 AND cierre_minutos % 60 = 0)
    OR (NOT abierto AND apertura_minutos IS NULL AND cierre_minutos IS NULL));
