package com.canchapp.reservas.application;

import com.canchapp.configuracion.domain.Complejo;
import com.canchapp.configuracion.domain.ConfiguracionComplejo;
import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.configuracion.domain.PoliticaReserva;
import com.canchapp.configuracion.domain.TipoCuenta;
import com.canchapp.reservas.application.ConsultarPagoEfectivoUseCase.PagoEfectivo;
import com.canchapp.reservas.domain.ReservaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Pago en efectivo de un cliente (RF-10, RF-24)")
class ConsultarPagoEfectivoUseCaseTest {

    private static final Long CLIENTE = 7L;

    private ReservaRepository reservas;
    private ConfiguracionRepository configuracion;
    private ConsultarPagoEfectivoUseCase caso;

    @BeforeEach
    void preparar() {
        reservas = mock(ReservaRepository.class);
        configuracion = mock(ConfiguracionRepository.class);
        caso = new ConsultarPagoEfectivoUseCase(reservas, configuracion);
        politica(1, true);
    }

    private void politica(int maxEfectivo, boolean limitarTrasInasistencia) {
        when(configuracion.obtener()).thenReturn(new ConfiguracionComplejo(
                new Complejo("Complejo Deportivo Calceta", "Calceta", "0969908865", "Banco Pichincha",
                        TipoCuenta.AHORROS, "2201234567", "Complejo Deportivo Calceta"),
                new PoliticaReserva(15, 3, maxEfectivo, 3, limitarTrasInasistencia), Instant.EPOCH));
    }

    @Test
    @DisplayName("dado un cliente sin reservas en efectivo ni inasistencias, entonces puede pagar en efectivo")
    void puedePagar() {
        assertThat(caso.ejecutar(CLIENTE)).isEqualTo(new PagoEfectivo(true, null, 0));
    }

    @Test
    @DisplayName("dado un cliente con una reserva en efectivo por pagar y máximo 1, entonces no puede (RN-07)")
    void maximoAlcanzado() {
        when(reservas.contarEfectivoPorPagar(CLIENTE)).thenReturn(1);

        PagoEfectivo p = caso.ejecutar(CLIENTE);

        assertThat(p.permitido()).isFalse();
        assertThat(p.motivo()).contains("Ya tienes una reserva en efectivo por pagar");
    }

    @Test
    @DisplayName("dado un cliente con una inasistencia y la política activa, entonces no puede y se cuenta la inasistencia (RN-08)")
    void inasistenciaLimita() {
        when(reservas.contarInasistencias(CLIENTE)).thenReturn(1);

        PagoEfectivo p = caso.ejecutar(CLIENTE);

        assertThat(p.permitido()).isFalse();
        assertThat(p.inasistencias()).isEqualTo(1);
        assertThat(p.motivo()).contains("inasistencia anterior");
    }

    @Test
    @DisplayName("dada una inasistencia con la política apagada, entonces puede pagar y la inasistencia se sigue mostrando")
    void inasistenciaSinPolitica() {
        politica(1, false);
        when(reservas.contarInasistencias(CLIENTE)).thenReturn(2);

        assertThat(caso.ejecutar(CLIENTE)).isEqualTo(new PagoEfectivo(true, null, 2));
    }

    @Test
    @DisplayName("dado un complejo que no recibe efectivo, entonces nadie puede pagar en efectivo")
    void efectivoDesactivado() {
        politica(0, true);

        PagoEfectivo p = caso.ejecutar(CLIENTE);

        assertThat(p.permitido()).isFalse();
        assertThat(p.motivo()).contains("no recibe reservas en efectivo");
    }
}
