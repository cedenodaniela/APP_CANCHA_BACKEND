-- V9: índices para los procesos automáticos de cada minuto (RF-13).

-- Los avisos que se envían una sola vez por reserva (por expirar, expirada y recordatorio del
-- partido) no se repiten aunque la tarea corra dos veces o en paralelo: las tareas son idempotentes.
CREATE UNIQUE INDEX ux_aviso_una_vez_por_reserva ON aviso (reserva_id, tipo)
    WHERE tipo IN ('POR_EXPIRAR', 'RESERVA_EXPIRADA', 'RECORDATORIO_PARTIDO');

-- Las tareas buscan reservas por estado y fecha cada minuto.
CREATE INDEX ix_reserva_estado_fecha ON reserva (estado, fecha);
