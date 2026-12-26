package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

class JwtSecretStartupIT {

    @Test
    void refusesToStartWithShortSecret() {
        assertThatThrownBy(() -> start("curto"))
                .hasRootCauseMessage("JWT_SECRET tem de ter pelo menos 32 bytes");
    }

    @Test
    void refusesToStartWithoutSecret() {
        assertThatThrownBy(() -> start(""))
                .hasRootCauseMessage("JWT_SECRET em falta");
    }

    // JWT_SECRET como argumento de linha de comando passa a frente de uma variavel de ambiente que exista na maquina
    private void start(String jwtSecret) {
        ConfigurableApplicationContext context = new SpringApplicationBuilder(InternshipLogbookApplication.class)
                .run("--JWT_SECRET=" + jwtSecret,
                        "--server.port=0",
                        "--S3_ACCESS_KEY=teste",
                        "--S3_SECRET_KEY=palavra-passe-de-teste",
                        "--spring.datasource.url=" + IntegrationTest.POSTGRES.getJdbcUrl(),
                        "--spring.datasource.username=" + IntegrationTest.POSTGRES.getUsername(),
                        "--spring.datasource.password=" + IntegrationTest.POSTGRES.getPassword());
        context.close();
    }
}
