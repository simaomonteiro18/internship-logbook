package com.simaomonteiro.internshiplogbook.jobs;

import com.simaomonteiro.internshiplogbook.crosstenant.ExpiredRowsCleanup;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// limpeza diaria (decisao 5). Os links do tutor nunca se apagam: os registos validados apontam para eles
@Component
public class CleanupJob {

    public static final long LOCK_KEY = 5_100_002L;
    static final Duration REFRESH_TOKEN_GRACE = Duration.ofDays(1);
    static final Duration SENT_RETENTION = Duration.ofDays(30);

    private static final Logger log = LoggerFactory.getLogger(CleanupJob.class);

    private final AdvisoryLock lock;
    private final ExpiredRowsCleanup cleanup;
    private final Clock clock;

    CleanupJob(AdvisoryLock lock, ExpiredRowsCleanup cleanup, Clock clock) {
        this.lock = lock;
        this.cleanup = cleanup;
        this.clock = clock;
    }

    @Scheduled(cron = "${cleanup.cron}", zone = "Europe/Lisbon")
    void scheduled() {
        cleanUp();
    }

    // devolve false quando outra instancia ja esta a correr o job
    public boolean cleanUp() {
        boolean ran = lock.runExclusively(LOCK_KEY, () -> {
            Instant now = clock.instant();
            int refreshTokens = cleanup.deleteRefreshTokensExpiredBefore(now.minus(REFRESH_TOKEN_GRACE));
            int outboxMessages = cleanup.deleteOutboxMessagesSentBefore(now.minus(SENT_RETENTION));
            log.info("Limpeza: {} linhas apagadas de refresh_token e {} de outbox_message", refreshTokens, outboxMessages);
        });
        if (!ran) {
            log.info("Limpeza nao corrida: outra instancia tem o lock {}", LOCK_KEY);
        }
        return ran;
    }
}
