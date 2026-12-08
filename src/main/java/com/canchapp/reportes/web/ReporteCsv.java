package com.canchapp.reportes.web;

import com.canchapp.reportes.application.GenerarReporteUseCase.ClienteInasistente;
import com.canchapp.reportes.application.GenerarReporteUseCase.Dia;
import com.canchapp.reportes.application.GenerarReporteUseCase.Ocupacion;
import com.canchapp.reportes.application.GenerarReporteUseCase.OcupacionCancha;
import com.canchapp.reportes.application.GenerarReporteUseCase.OcupacionFranja;
import com.canchapp.reportes.application.GenerarReporteUseCase.Reporte;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Convierte un reporte de RF-17 en el CSV que descarga el panel web (RF-23).
 * <p>
 * El CSV lleva los mismos valores que la pantalla, en secciones: periodo, ocupación (total, por franja,
 * por cancha y por cancha y franja), ingresos, reservas, detalle por día y clientes con inasistencias.
 * <p>
 * Está pensado para abrirse con doble clic en Excel en español, que es como lo usará el administrador:
 * <ul>
 *   <li>Columnas separadas por punto y coma y decimales con coma (configuración regional en español).</li>
 *   <li>UTF-8 con BOM, para que las tildes y la «ñ» se vean bien.</li>
 *   <li>Fechas «dd/MM/aaaa», que Excel reconoce como fecha.</li>
 *   <li>Un texto que empieza con {@code = + - @} se antepone con un apóstrofo, para que un nombre de
 *   cliente no se ejecute como fórmula al abrir el archivo (inyección de CSV).</li>
 * </ul>
 */
public final class ReporteCsv {

    /** Marca de orden de bytes de UTF-8: Excel la necesita para leer las tildes. */
    public static final String BOM = "﻿";
    static final char SEPARADOR = ';';
    private static final String FIN_DE_LINEA = "\r\n";
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private ReporteCsv() {
    }

    /** El CSV completo, con BOM y finales de línea CRLF (RFC 4180). */
    public static String generar(Reporte r) {
        List<List<String>> filas = new ArrayList<>();
        filas.add(List.of("Reporte de CanchApp"));
        filas.add(List.of("Desde", fecha(r.desde())));
        filas.add(List.of("Hasta", fecha(r.hasta())));
        filas.add(List.of());

        filas.add(List.of("Ocupación"));
        filas.add(List.of("Cancha", "Franja", "Horas disponibles", "Horas reservadas", "Ocupación (%)"));
        filas.add(ocupacion("Todas", "Todo el día", r.ocupacion()));
        for (OcupacionFranja f : r.porFranja()) {
            filas.add(ocupacion("Todas", franja(f), f.ocupacion()));
        }
        for (OcupacionCancha c : r.porCancha()) {
            filas.add(ocupacion(c.nombre(), "Todo el día", c.ocupacion()));
            for (OcupacionFranja f : c.porFranja()) {
                filas.add(ocupacion(c.nombre(), franja(f), f.ocupacion()));
            }
        }
        filas.add(List.of());

        filas.add(List.of("Ingresos"));
        filas.add(List.of("Concepto", "Monto (USD)"));
        filas.add(List.of("Transferencias", numero(r.ingresos().transferencias())));
        filas.add(List.of("Efectivo", numero(r.ingresos().efectivo())));
        filas.add(List.of("Cobrado (transferencias + efectivo)", numero(r.ingresos().cobrado())));
        filas.add(List.of("Saldo a favor aplicado", numero(r.ingresos().saldoAplicado())));
        filas.add(List.of());

        filas.add(List.of("Reservas"));
        filas.add(List.of("Concepto", "Cantidad"));
        filas.add(List.of("Pagadas", String.valueOf(r.reservas().pagadas())));
        filas.add(List.of("Canceladas", String.valueOf(r.reservas().canceladas())));
        filas.add(List.of("Saldo a favor por cancelaciones (USD)", numero(r.reservas().saldoPorCancelaciones())));
        filas.add(List.of("Expiradas", String.valueOf(r.reservas().expiradas())));
        filas.add(List.of("Rechazadas", String.valueOf(r.reservas().rechazadas())));
        filas.add(List.of("Inasistencias", String.valueOf(r.reservas().inasistencias())));
        filas.add(List.of());

        filas.add(List.of("Por día"));
        filas.add(List.of("Fecha", "Horas reservadas", "Cobrado (USD)"));
        for (Dia d : r.porDia()) {
            filas.add(List.of(fecha(d.fecha()), numero(d.horasReservadas()), numero(d.cobrado())));
        }
        filas.add(List.of());

        filas.add(List.of("Clientes con inasistencias"));
        filas.add(List.of("Cliente", "Teléfono", "Inasistencias"));
        for (ClienteInasistente c : r.inasistentes()) {
            filas.add(List.of(c.nombre(), c.telefono() == null ? "" : c.telefono(), String.valueOf(c.inasistencias())));
        }

        StringBuilder csv = new StringBuilder(BOM);
        for (List<String> fila : filas) {
            for (int i = 0; i < fila.size(); i++) {
                if (i > 0) {
                    csv.append(SEPARADOR);
                }
                csv.append(celda(fila.get(i)));
            }
            csv.append(FIN_DE_LINEA);
        }
        return csv.toString();
    }

    /** Nombre del archivo: {@code reporte-canchapp-2026-12-01-a-2026-12-31.csv}. */
    public static String nombreArchivo(Reporte r) {
        return "reporte-canchapp-" + r.desde() + "-a-" + r.hasta() + ".csv";
    }

    private static List<String> ocupacion(String cancha, String franja, Ocupacion o) {
        return List.of(cancha, franja, numero(o.horasDisponibles()), numero(o.horasReservadas()), numero(o.porcentaje()));
    }

    private static String franja(OcupacionFranja f) {
        return f.inicio() + " a " + f.fin();
    }

    private static String fecha(LocalDate fecha) {
        return FECHA.format(fecha);
    }

    /** Con la misma escala que la pantalla y coma decimal. */
    static String numero(BigDecimal valor) {
        return valor.toPlainString().replace('.', ',');
    }

    /** Escapa según RFC 4180 y neutraliza fórmulas. */
    static String celda(String texto) {
        String valor = texto;
        if (!valor.isEmpty() && "=+-@\t\r".indexOf(valor.charAt(0)) >= 0) {
            valor = "'" + valor;
        }
        if (valor.indexOf(SEPARADOR) >= 0 || valor.indexOf('"') >= 0 || valor.indexOf('\n') >= 0 || valor.indexOf('\r') >= 0) {
            valor = '"' + valor.replace("\"", "\"\"") + '"';
        }
        return valor;
    }
}
