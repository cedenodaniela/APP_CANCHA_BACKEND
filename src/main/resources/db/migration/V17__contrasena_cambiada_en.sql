-- DERCAS 0.8 · Cambiar o restablecer la contraseña cierra las sesiones de los otros dispositivos (RF-24):
-- los tokens emitidos antes de este momento dejan de servir.
ALTER TABLE usuario ADD COLUMN contrasena_cambiada_en TIMESTAMP;
