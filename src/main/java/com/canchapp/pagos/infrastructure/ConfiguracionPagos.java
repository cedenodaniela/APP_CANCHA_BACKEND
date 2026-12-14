package com.canchapp.pagos.infrastructure;

import com.canchapp.pagos.application.ConsultarHistorialComprobantesUseCase;
import com.canchapp.pagos.domain.RevisionesComprobante;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.notificaciones.domain.Notificador;
import com.canchapp.configuracion.domain.ConfiguracionRepository;
import com.canchapp.pagos.application.CancelarReservaUseCase;
import com.canchapp.pagos.application.CobrarEfectivoUseCase;
import com.canchapp.pagos.application.ConsultarSaldoUseCase;
import com.canchapp.pagos.application.ListarComprobantesPendientesUseCase;
import com.canchapp.pagos.application.ObtenerComprobanteUseCase;
import com.canchapp.pagos.application.VerificarComprobanteUseCase;
import com.canchapp.pagos.application.SubirComprobanteUseCase;
import com.canchapp.pagos.domain.ComprobanteRepository;
import com.canchapp.pagos.domain.SaldoRepository;
import com.canchapp.reservas.application.TextosAviso;
import com.canchapp.reservas.domain.ReservaRepository;
import com.canchapp.reservas.domain.SaldoDeReservas;
import com.canchapp.shared.domain.Transacciones;
import com.canchapp.shared.domain.imagenes.AlmacenamientoImagenes;
import com.canchapp.shared.domain.imagenes.ConvertidorWebp;
import com.canchapp.usuarios.domain.UsuarioRepository;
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
                                                           AlmacenamientoImagenes almacenamiento,
                                                           CanchaRepository canchas, Notificador notificador,
                                                           Clock reloj) {
        return new SubirComprobanteUseCase(reservas, comprobantes, convertidor, almacenamiento,
                new TextosAviso(canchas), notificador, reloj);
    }

    @Bean
    public ObtenerComprobanteUseCase obtenerComprobanteUseCase(ReservaRepository reservas,
                                                               ComprobanteRepository comprobantes,
                                                               AlmacenamientoImagenes almacenamiento) {
        return new ObtenerComprobanteUseCase(reservas, comprobantes, almacenamiento);
    }

    @Bean
    public ListarComprobantesPendientesUseCase listarComprobantesPendientesUseCase(ReservaRepository reservas,
                                                                                   ComprobanteRepository comprobantes,
                                                                                   UsuarioRepository usuarios,
                                                                                   CanchaRepository canchas) {
        return new ListarComprobantesPendientesUseCase(reservas, comprobantes, usuarios, canchas);
    }

    @Bean
    public VerificarComprobanteUseCase verificarComprobanteUseCase(ReservaRepository reservas, CanchaRepository canchas,
                                                                   Notificador notificador, SaldoDeReservas saldo,
                                                                   RevisionesComprobante revisiones,
                                                                   Transacciones transacciones, Clock reloj) {
        return new VerificarComprobanteUseCase(reservas, canchas, notificador, saldo, revisiones, transacciones, reloj);
    }

    @Bean
    public ConsultarHistorialComprobantesUseCase consultarHistorialComprobantesUseCase(RevisionesComprobante revisiones) {
        return new ConsultarHistorialComprobantesUseCase(revisiones);
    }

    @Bean
    public CobrarEfectivoUseCase cobrarEfectivoUseCase(ReservaRepository reservas, Clock reloj) {
        return new CobrarEfectivoUseCase(reservas, reloj);
    }

    @Bean
    public CancelarReservaUseCase cancelarReservaUseCase(ReservaRepository reservas, SaldoRepository saldos,
                                                         ConfiguracionRepository configuracion, UsuarioRepository usuarios,
                                                         Notificador notificador, Transacciones transacciones, Clock reloj) {
        return new CancelarReservaUseCase(reservas, saldos, configuracion, usuarios, notificador, transacciones, reloj);
    }

    @Bean
    public ConsultarSaldoUseCase consultarSaldoUseCase(SaldoRepository saldos) {
        return new ConsultarSaldoUseCase(saldos);
    }
}
