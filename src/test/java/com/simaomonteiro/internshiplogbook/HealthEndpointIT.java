package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HealthEndpointIT extends IntegrationTest {

    record Health(String status) {
    }

    @Test
    void healthIsUpWithoutToken() {
        Health health = api()
                .get()
                .uri("/actuator/health")
                .retrieve()
                .body(Health.class);

        assertThat(health.status()).isEqualTo("UP");
    }
}
