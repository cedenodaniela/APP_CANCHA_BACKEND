package com.canchapp.reservas.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Reservas · regla del pago en efectivo (RF-10)")
class ReglaEfectivoTest {

    @Test
    @DisplayName("dado un cliente sin reservas en efectivo ni inasistencias, cuando reserva, entonces puede pagar en efectivo")
    void puede() {
        assertThat(ReglaEfectivo.motivoParaNoPermitir(0, 1, 0, true)).isEmpty();
    }

    @Test
    @DisplayName("dada una reserva en efectivo por pagar y un máximo de 1, cuando reserva otra, entonces no puede (RN-07)")
    void maximoAlcanzado() {
        assertThat(ReglaEfectivo.motivoParaNoPermitir(1, 1, 0, true))
                .hasValue("Ya tienes una reserva en efectivo por pagar. Para reservar otra, paga por transferencia.");
        assertThat(ReglaEfectivo.motivoParaNoPermitir(1, 2, 0, true)).isEmpty();
        assertThat(ReglaEfectivo.motivoParaNoPermitir(2, 2, 0, true)).get().asString().contains("2 reservas");
    }

    @Test
    @DisplayName("dada una inasistencia, cuando la política limita, entonces solo transferencia; si no limita, puede (RN-08)")
    void inasistencia() {
        assertThat(ReglaEfectivo.motivoParaNoPermitir(0, 1, 1, true))
                .hasValue("Por una inasistencia anterior, solo puedes reservar pagando por transferencia.");
        assertThat(ReglaEfectivo.motivoParaNoPermitir(0, 1, 1, false)).isEmpty();
    }

    @Test
    @DisplayName("dado un máximo de 0, cuando reserva, entonces el complejo no recibe efectivo")
    void sinEfectivo() {
        assertThat(ReglaEfectivo.motivoParaNoPermitir(0, 0, 0, false)).get().asString().startsWith("El complejo no recibe");
    }
}
