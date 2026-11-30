package com.canchapp.pagos.infrastructure;

import com.canchapp.pagos.application.ObtenerComprobanteUseCase;
import com.canchapp.pagos.application.SubirComprobanteUseCase;
import com.canchapp.pagos.domain.ComprobanteRepository;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.shared.domain.imagenes.AlmacenamientoImagenes;
import com.canchapp.shared.domain.imagenes.ConvertidorWebp;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Declara los casos de uso del módulo {@code pagos} como beans de Spring. Los casos de uso son Java
 * puro (AGENTS.md §4): Spring se agrega aquí, en infraestructura.
 */
@Configuration
public class ConfiguracionPagos {

    @Bean
    public SubirComprobanteUseCase subirComprobanteUseCase(ReservaRepository reservas, ComprobanteRepository comprobantes,
                                                           ConvertidorWebp convertidor,
                                                           AlmacenamientoImagenes almacenamiento, Clock reloj) {
        return new SubirComprobanteUseCase(reservas, comprobantes, convertidor, almacenamiento, reloj);
    }

    @Bean
    public ObtenerComprobanteUseCase obtenerComprobanteUseCase(ReservaRepository reservas,
                                                               ComprobanteRepository comprobantes,
                                                               AlmacenamientoImagenes almacenamiento) {
        return new ObtenerComprobanteUseCase(reservas, comprobantes, almacenamiento);
    }
}
