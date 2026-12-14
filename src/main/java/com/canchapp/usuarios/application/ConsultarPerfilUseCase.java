package com.canchapp.usuarios.application;

import com.canchapp.pagos.application.ConsultarSaldoUseCase;
import com.canchapp.reservas.application.ConsultarPagoEfectivoUseCase;
import com.canchapp.reservas.application.ConsultarPagoEfectivoUseCase.PagoEfectivo;
import com.canchapp.usuarios.domain.CuentaNoDisponibleException;
import com.canchapp.usuarios.domain.Rol;
import com.canchapp.usuarios.domain.Usuario;
import com.canchapp.usuarios.domain.UsuarioRepository;

import java.math.BigDecimal;

/**
 * «Mi perfil»: la cuenta del usuario del token y, si es cliente, su situación de pago (RF-24).
 * <p>
 * El saldo y el pago en efectivo se piden a los casos de uso de {@code pagos} y {@code reservas}: este
 * módulo no repite sus reglas ni toca su persistencia.
 *
 * @see "RF-24 · Mi perfil"
 */
public class ConsultarPerfilUseCase {

    /** La cuenta y, solo para un cliente, su saldo y su pago en efectivo; {@code null} para un administrador. */
    public record Perfil(Usuario usuario, DatosCliente cliente) {
    }

    /**
     * @param saldoFavor   el mismo saldo de RF-11
     * @param pagoEfectivo si puede pagar en efectivo, el motivo si no puede y sus inasistencias (RF-10)
     */
    public record DatosCliente(BigDecimal saldoFavor, PagoEfectivo pagoEfectivo) {
    }

    private final UsuarioRepository usuarios;
    private final ConsultarSaldoUseCase saldo;
    private final ConsultarPagoEfectivoUseCase pagoEfectivo;

    public ConsultarPerfilUseCase(UsuarioRepository usuarios, ConsultarSaldoUseCase saldo,
                                  ConsultarPagoEfectivoUseCase pagoEfectivo) {
        this.usuarios = usuarios;
        this.saldo = saldo;
        this.pagoEfectivo = pagoEfectivo;
    }

    /**
     * @param usuarioId el del token
     * @throws CuentaNoDisponibleException si la cuenta ya no existe o está desactivada
     */
    public Perfil ejecutar(Long usuarioId) {
        Usuario usuario = usuarios.findById(usuarioId).filter(Usuario::isActivo)
                .orElseThrow(CuentaNoDisponibleException::new);
        if (usuario.getRol() != Rol.CLIENTE) {
            return new Perfil(usuario, null);
        }
        return new Perfil(usuario, new DatosCliente(saldo.ejecutar(usuarioId).saldo(), pagoEfectivo.ejecutar(usuarioId)));
    }
}
