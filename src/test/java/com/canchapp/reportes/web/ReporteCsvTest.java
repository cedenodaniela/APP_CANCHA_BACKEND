package com.canchapp.reportes.web;

import com.canchapp.reportes.application.GenerarReporteUseCase.ClienteInasistente;
import com.canchapp.reportes.application.GenerarReporteUseCase.Conteos;
import com.canchapp.reportes.application.GenerarReporteUseCase.Dia;
import com.canchapp.reportes.application.GenerarReporteUseCase.Ingresos;
import com.canchapp.reportes.application.GenerarReporteUseCase.Ocupacion;
import com.canchapp.reportes.application.GenerarReporteUseCase.OcupacionCancha;
import com.canchapp.reportes.application.GenerarReporteUseCase.OcupacionFranja;
import com.canchapp.reportes.application.GenerarReporteUseCase.Reporte;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("CSV de reportes (RF-23)")
class ReporteCsvTest {

    private static final LocalDate DESDE = LocalDate.of(2026, 12, 1);
    private static final LocalDate HASTA = LocalDate.of(2026, 12, 2);

    private static Ocupacion ocupacion(String disponibles, String reservadas, String porcentaje) {
        return new Ocupacion(new BigDecimal(disponibles), new BigDecimal(reservadas), new BigDecimal(porcentaje));
    }

    private static Reporte reporte(List<ClienteInasistente> inasistentes) {
        Ocupacion total = ocupacion("56.0", "10.0", "17.9");
        Ocupacion tarde = ocupacion("16.0", "6.0", "37.5");
        return new Reporte(DESDE, HASTA, total,
                List.of(new OcupacionCancha(1L, "Cancha 1", ocupacion("28.0", "7.0", "25.0"),
                        List.of(new OcupacionFranja("18:00", "24:00", ocupacion("8.0", "4.0", "50.0"))))),
                List.of(new OcupacionFranja("18:00", "24:00", tarde)),
                new Ingresos(new BigDecimal("90.00"), new BigDecimal("45.00"), new BigDecimal("135.00"), new BigDecimal("20.00")),
                new Conteos(5, 2, new BigDecimal("40.00"), 1, 0, 1),
                List.of(new Dia(DESDE, new BigDecimal("6.0"), new BigDecimal("90.00")),
                        new Dia(HASTA, new BigDecimal("4.0"), new BigDecimal("45.00"))),
                inasistentes);
    }

    private static List<String> lineas(String csv) {
        return List.of(csv.substring(ReporteCsv.BOM.length()).split("\r\n", -1));
    }

    @Test
    @DisplayName("dado un reporte, cuando se exporta, entonces empieza con BOM y separa con punto y coma y CRLF")
    void formato() {
        String csv = ReporteCsv.generar(reporte(List.of()));

        assertThat(csv).startsWith(ReporteCsv.BOM + "Reporte de CanchApp\r\n");
        assertThat(lineas(csv)).contains("Desde;01/12/2026", "Hasta;02/12/2026");
        assertThat(csv).endsWith("\r\n");
    }

    @Test
    @DisplayName("dado un reporte, cuando se exporta, entonces lleva los mismos valores de la pantalla con coma decimal")
    void mismosValores() {
        List<String> lineas = lineas(ReporteCsv.generar(reporte(List.of())));

        assertThat(lineas).contains(
                "Cancha;Franja;Horas disponibles;Horas reservadas;Ocupación (%)",
                "Todas;Todo el día;56,0;10,0;17,9",
                "Todas;18:00 a 24:00;16,0;6,0;37,5",
                "Cancha 1;Todo el día;28,0;7,0;25,0",
                "Cancha 1;18:00 a 24:00;8,0;4,0;50,0",
                "Transferencias;90,00",
                "Efectivo;45,00",
                "Cobrado (transferencias + efectivo);135,00",
                "Saldo a favor aplicado;20,00",
                "Pagadas;5",
                "Canceladas;2",
                "Saldo a favor por cancelaciones (USD);40,00",
                "Expiradas;1",
                "Rechazadas;0",
                "Inasistencias;1",
                "01/12/2026;6,0;90,00",
                "02/12/2026;4,0;45,00");
    }

    @Test
    @DisplayName("dados clientes con inasistencias, entonces los lista con nombre, teléfono y cantidad")
    void inasistentes() {
        List<String> lineas = lineas(ReporteCsv.generar(reporte(List.of(
                new ClienteInasistente(7L, "Ana Mera", "0991234567", 2),
                new ClienteInasistente(8L, "Luis Vera", null, 1)))));

        assertThat(lineas).contains("Cliente;Teléfono;Inasistencias", "Ana Mera;0991234567;2", "Luis Vera;;1");
    }

    @Test
    @DisplayName("dado un nombre con punto y coma o comillas, entonces va entre comillas y escapado")
    void escapa() {
        assertThat(ReporteCsv.celda("Pérez; Ana")).isEqualTo("\"Pérez; Ana\"");
        assertThat(ReporteCsv.celda("Ana \"la 10\"")).isEqualTo("\"Ana \"\"la 10\"\"\"");
        assertThat(ReporteCsv.celda("Ana\nMera")).isEqualTo("\"Ana\nMera\"");
    }

    @Test
    @DisplayName("dado un nombre que empieza como fórmula, entonces se neutraliza para que Excel no lo ejecute")
    void neutralizaFormulas() {
        List<String> lineas = lineas(ReporteCsv.generar(reporte(List.of(
                new ClienteInasistente(9L, "=HYPERLINK(\"http://x\")", "+593", 1)))));

        assertThat(ReporteCsv.celda("@SUMA(A1)")).isEqualTo("'@SUMA(A1)");
        assertThat(ReporteCsv.celda("-2")).isEqualTo("'-2");
        assertThat(lineas).contains("\"'=HYPERLINK(\"\"http://x\"\")\";'+593;1");
    }

    @Test
    @DisplayName("dado el rango, entonces el archivo se llama con las dos fechas")
    void nombre() {
        assertThat(ReporteCsv.nombreArchivo(reporte(List.of()))).isEqualTo("reporte-canchapp-2026-12-01-a-2026-12-02.csv");
    }
}
