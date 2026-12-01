package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.reservas.domain.MetodoPago;
import com.canchapp.reservas.domain.Reserva;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Cómo se nombra una reserva en los avisos, en español y en la zona del complejo. Lo usan también los
 * avisos de {@code pagos} (RF-16), para que una reserva se nombre igual en todos.
 */
public final class TextosAviso {

    private static final Locale LOCALE_EC = Locale.forLanguageTag("es-EC");
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", LOCALE_EC);

    private final CanchaRepository canchas;

    public TextosAviso(CanchaRepository canchas) {
        this.canchas = canchas;
    }

    /** «Cancha 1». */
    public String cancha(Reserva r) {
        return canchas.findById(r.getCanchaId()).map(Cancha::getNombre).orElse("tu cancha");
    }

    /** «18:00». */
    static String inicio(Reserva r) {
        return new HoraDelDia(r.getMinutoInicio()).texto();
    }

    /** «hoy», «mañana» o «el domingo 29 de noviembre». */
    static String dia(Reserva r, LocalDate hoy) {
        if (r.getFecha().equals(hoy)) {
            return "hoy";
        }
        if (r.getFecha().equals(hoy.plusDays(1))) {
            return "mañana";
        }
        return "el " + r.getFecha().format(FORMATO_FECHA);
    }

    /** «sábado 28 de noviembre, de 18:00 a 19:00». */
    public static String horario(Reserva r) {
        return r.getFecha().format(FORMATO_FECHA) + ", de " + inicio(r) + " a " + new HoraDelDia(r.getMinutoFin()).texto();
    }

    /** «Cancha 1 · sábado 28 de noviembre, de 18:00 a 19:00». */
    public String canchaYHorario(Reserva r) {
        return cancha(r) + " · " + horario(r);
    }

    /** «transferencia», «efectivo» o «saldo a favor». */
    public static String metodo(MetodoPago metodo) {
        return switch (metodo) {
            case TRANSFERENCIA -> "transferencia";
            case EFECTIVO -> "efectivo";
            case SALDO_FAVOR -> "saldo a favor";
        };
    }

    /** «Cancha 1 hoy de 18:00 a 19:00». */
    public String reserva(Reserva r, LocalDate hoy) {
        return cancha(r) + " " + dia(r, hoy) + " de " + inicio(r) + " a " + new HoraDelDia(r.getMinutoFin()).texto();
    }
}
