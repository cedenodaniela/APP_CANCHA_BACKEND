package com.canchapp.shared.infrastructure;

import com.canchapp.shared.domain.Transacciones;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/**
 * {@link Transacciones} con el administrador de transacciones de Spring. Los adaptadores JPA marcados
 * con {@code @Transactional} se suman a esta transacción.
 */
@Component
public class TransaccionesSpring implements Transacciones {

    private final TransactionTemplate plantilla;

    public TransaccionesSpring(PlatformTransactionManager administrador) {
        this.plantilla = new TransactionTemplate(administrador);
    }

    @Override
    public <T> T enTransaccion(Supplier<T> bloque) {
        return plantilla.execute(estado -> bloque.get());
    }
}
