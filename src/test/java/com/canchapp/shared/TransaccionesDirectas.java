package com.canchapp.shared;

import com.canchapp.shared.domain.Transacciones;

import java.util.function.Supplier;

/** Para las pruebas sin base de datos: ejecuta el bloque tal cual y cuenta cuántas veces se usó. */
public class TransaccionesDirectas implements Transacciones {

    private int abiertas;

    @Override
    public <T> T enTransaccion(Supplier<T> bloque) {
        abiertas++;
        return bloque.get();
    }

    public int abiertas() {
        return abiertas;
    }
}
