package com.simaomonteiro.internshiplogbook;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class ClockConfig {

    // o fuso so conta para datas como "hoje"; as horas guardadas sao Instant e nao dependem dele.
    // Lisboa e nao UTC: em horario de verao, a meia-noite e meia de hoje em Lisboa ainda e ontem em UTC
    static final ZoneId ZONE = ZoneId.of("Europe/Lisbon");

    @Bean
    Clock clock() {
        return Clock.system(ZONE);
    }
}
