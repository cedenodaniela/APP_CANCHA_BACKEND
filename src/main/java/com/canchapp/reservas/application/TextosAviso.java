package com.canchapp.reservas.application;

import com.canchapp.canchas.domain.Cancha;
import com.canchapp.canchas.domain.CanchaRepository;
import com.canchapp.horarios.domain.HoraDelDia;
import com.canchapp.reservas.domain.Reserva;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Cómo se nombra una reserva en los avisos al cliente, en español y en la zona del complejo. */
final class TextosAviso {

    private static final Locale LOCALE_EC = Locale.forLanguageTag("es-EC");
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", LOCALE_EC);

    private final CanchaRepository canchas;

    TextosAviso(CanchaRepository canchas) {
        this.canchas = canchas;
    }

    /** «Cancha 1». */
    String cancha(Reserva r) {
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

    /** «Cancha 1 hoy de 18:00 a 19:00». */
    String reserva(Reserva r, LocalDate hoy) {
        return cancha(r) + " " + dia(r, hoy) + " de " + inicio(r) + " a " + new HoraDelDia(r.getMinutoFin()).texto();
    }
}
