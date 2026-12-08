-- V15: administradores invitados desde el panel (RF-22).
-- Un administrador invitado existe antes de crear su contraseña: la columna password admite NULL,
-- pero solo en cuentas ADMINISTRADOR. Un cliente siempre se registra con contraseña (RF-01).
-- La invitación reutiliza la tabla recuperacion_contrasena de RF-02 (un solo uso, 30 minutos).

ALTER TABLE usuario ALTER COLUMN password DROP NOT NULL;

ALTER TABLE usuario
    ADD CONSTRAINT ck_usuario_password_cliente CHECK (password IS NOT NULL OR rol = 'ADMINISTRADOR');

CREATE INDEX ix_usuario_rol ON usuario (rol);
