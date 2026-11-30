package com.canchapp.pagos.domain;

import java.util.Optional;

/** Puerto de persistencia de los comprobantes (RF-08). Una reserva tiene como máximo uno. */
public interface ComprobanteRepository {

    Comprobante guardar(Comprobante comprobante);

    Optional<Comprobante> buscarPorReserva(Long reservaId);
}
