-- V11: saldo a favor usado en cada reserva (RF-11).
-- El saldo se descuenta del total y la diferencia se paga por transferencia o en efectivo (DERCAS P5).
-- Si la reserva expira, se rechaza o se cancela sin haberse pagado, este saldo vuelve al cliente.

ALTER TABLE reserva ADD COLUMN saldo_aplicado NUMERIC(8, 2) NOT NULL DEFAULT 0;
ALTER TABLE reserva ADD CONSTRAINT ck_reserva_saldo_aplicado CHECK (saldo_aplicado >= 0 AND saldo_aplicado <= total);
