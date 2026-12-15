package com.canchapp.notificaciones.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** El panel solo ofrece las notificaciones del navegador si el ambiente las tiene completas (DERCAS 0.9). */
class ConfiguracionPushWebTest {

    @Test
    @DisplayName("dada la configuración completa y el push activo, entonces se entrega al panel")
    void completa() {
        ConfiguracionPushWeb web = ConfiguracionPushWeb.de(true, " clave ", "canchapp", "123", "1:123:web:abc", "BVapid");

        assertThat(web.activa()).isTrue();
        assertThat(web.apiKey()).isEqualTo("clave");
        assertThat(web.vapidKey()).isEqualTo("BVapid");
    }

    @Test
    @DisplayName("dado que falta la clave VAPID o el backend no tiene push, entonces queda apagada y sin datos")
    void incompleta() {
        assertThat(ConfiguracionPushWeb.de(true, "clave", "canchapp", "123", "app", " "))
                .isEqualTo(new ConfiguracionPushWeb(false, null, null, null, null, null));
        assertThat(ConfiguracionPushWeb.de(false, "clave", "canchapp", "123", "app", "BVapid").activa()).isFalse();
    }
}
