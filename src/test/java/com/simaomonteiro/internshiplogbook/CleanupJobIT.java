package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;

import com.simaomonteiro.internshiplogbook.jobs.CleanupJob;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class CleanupJobIT extends IntegrationTest {

    @Autowired
    CleanupJob job;

    long schoolA;
    long schoolB;
    long rita;
    long internship;

    @BeforeEach
    void data() {
        schoolA = insertSchool("Escola A");
        long ana = insertIntern(schoolA, "Ana Silva", "ana@escola-a.pt", "palavra-passe-da-ana");
        long carla = insertSupervisor(schoolA, "Carla Sousa", "carla@escola-a.pt", "palavra-passe-da-carla");
        long oficina = insertCompany(schoolA, "Oficina Lda");
        rita = insertTutor(schoolA, oficina, "Rita Gomes", "rita@oficina.pt");
        internship = insertInternship(schoolA, ana, carla, rita, oficina,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 300);
        schoolB = insertSchool("Escola B");
    }

    @Test
    void deletesRefreshTokensExpiredMoreThanOneDayAgoAndKeepsTheOthers() {
        Instant now = CLOCK.instant();
        insertRefreshToken(schoolA, "apagado-a", now.minus(Duration.ofDays(1)).minusSeconds(1));
        insertRefreshToken(schoolB, "apagado-b", now.minus(Duration.ofDays(10)));
        insertRefreshToken(schoolA, "um-dia-certo", now.minus(Duration.ofDays(1)));
        insertRefreshToken(schoolA, "expirado-ha-pouco", now.minus(Duration.ofHours(23)));
        insertRefreshToken(schoolB, "valido", now.plus(Duration.ofDays(6)));

        assertThat(job.cleanUp()).isTrue();

        assertThat(refreshTokenHashes()).containsExactlyInAnyOrder(
                sha256Hex("um-dia-certo"), sha256Hex("expirado-ha-pouco"), sha256Hex("valido"));
    }

    @Test
    void deletesSentRowsOlderThanThirtyDaysAndKeepsRecentOnesAndAllFailed() {
        Instant now = CLOCK.instant();
        UUID oldSentA = insertOutboxMessage(schoolA, "SENT", now.minus(Duration.ofDays(31)));
        UUID oldSentB = insertOutboxMessage(schoolB, "SENT", now.minus(Duration.ofDays(45)));
        UUID recentSent = insertOutboxMessage(schoolA, "SENT", now.minus(Duration.ofDays(29)));
        UUID oldFailed = insertOutboxMessage(schoolA, "FAILED", now.minus(Duration.ofDays(90)));
        UUID recentFailed = insertOutboxMessage(schoolB, "FAILED", now.minus(Duration.ofDays(2)));
        UUID oldPending = insertOutboxMessage(schoolA, "PENDING", now.minus(Duration.ofDays(40)));

        job.cleanUp();

        assertThat(outboxIds()).containsExactlyInAnyOrder(recentSent, oldFailed, recentFailed, oldPending)
                .doesNotContain(oldSentA, oldSentB);
    }

    @Test
    void neverTouchesTutorLinks() {
        // um link expirado e revogado ha muito, e outro usado numa validacao
        long oldLink = insertTutorLink(schoolA, rita);
        long usedLink = insertTutorLink(schoolA, rita);
        jdbcTemplate.update("UPDATE tutor_link SET expires_at = ?, revoked_at = ?, created_at = ? WHERE id IN (?, ?)",
                CLOCK.instant().minus(Duration.ofDays(90)).atOffset(ZoneOffset.UTC),
                CLOCK.instant().minus(Duration.ofDays(90)).atOffset(ZoneOffset.UTC),
                CLOCK.instant().minus(Duration.ofDays(97)).atOffset(ZoneOffset.UTC),
                oldLink, usedLink);
        jdbcTemplate.update("""
                        INSERT INTO hour_registry (tenant_id, internship_id, work_date, start_time, end_time, break_minutes,
                                                   status, validated_by, validated_via_link_id, validated_at,
                                                   created_at, updated_at)
                        VALUES (?, ?, '2026-09-02', '09:00', '17:00', 60, 'APPROVED', ?, ?, now(), now(), now())
                        """,
                schoolA, internship, rita, usedLink);

        job.cleanUp();

        assertThat(jdbcTemplate.queryForList("SELECT id FROM tutor_link", Long.class))
                .containsExactlyInAnyOrder(oldLink, usedLink);
    }

    @Test
    void logsHowManyRowsItDeletedFromEachTable(CapturedOutput output) {
        Instant now = CLOCK.instant();
        insertRefreshToken(schoolA, "apagado-1", now.minus(Duration.ofDays(3)));
        insertRefreshToken(schoolA, "apagado-2", now.minus(Duration.ofDays(4)));
        insertRefreshToken(schoolA, "apagado-3", now.minus(Duration.ofDays(5)));
        insertOutboxMessage(schoolA, "SENT", now.minus(Duration.ofDays(60)));

        job.cleanUp();

        assertThat(output).contains("Limpeza: 3 linhas apagadas de refresh_token e 1 de outbox_message");
    }

    @Test
    void doesNothingWhenAnotherConnectionHoldsTheLock(CapturedOutput output) throws Exception {
        insertRefreshToken(schoolA, "expirado", CLOCK.instant().minus(Duration.ofDays(3)));
        UUID oldSent = insertOutboxMessage(schoolA, "SENT", CLOCK.instant().minus(Duration.ofDays(60)));

        try (Connection other = POSTGRES.createConnection("");
             PreparedStatement lock = other.prepareStatement("SELECT pg_advisory_lock(?)")) {
            lock.setLong(1, CleanupJob.LOCK_KEY);
            lock.execute();

            assertThat(job.cleanUp()).isFalse();
        }

        assertThat(refreshTokenHashes()).containsExactly(sha256Hex("expirado"));
        assertThat(outboxIds()).containsExactly(oldSent);
        assertThat(output).contains("Limpeza nao corrida: outra instancia tem o lock " + CleanupJob.LOCK_KEY);
    }

    private void insertRefreshToken(long tenantId, String token, Instant expiresAt) {
        Instant createdAt = expiresAt.minus(Duration.ofDays(7));
        jdbcTemplate.update("""
                        INSERT INTO refresh_token
                            (tenant_id, user_id, role, token_hash, session_started_at, expires_at, created_at)
                        VALUES (?, 1, 'INTERN', ?, ?, ?, ?)
                        """,
                tenantId, sha256Hex(token), createdAt.atOffset(ZoneOffset.UTC), expiresAt.atOffset(ZoneOffset.UTC),
                createdAt.atOffset(ZoneOffset.UTC));
    }

    // sent_at so nas SENT; as outras ficam com a mesma idade no created_at
    private UUID insertOutboxMessage(long tenantId, String status, Instant at) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                        INSERT INTO outbox_message (id, tenant_id, type, payload, status, attempts, next_attempt_at,
                                                    created_at, sent_at)
                        VALUES (?, ?, 'TUTOR_LINK', ?::JSONB, ?, 1, ?, ?, ?)
                        """,
                id, tenantId, "{\"tutorId\": " + rita + "}", status, at.atOffset(ZoneOffset.UTC),
                at.minusSeconds(60).atOffset(ZoneOffset.UTC),
                "SENT".equals(status) ? at.atOffset(ZoneOffset.UTC) : null);
        return id;
    }

    private List<String> refreshTokenHashes() {
        return jdbcTemplate.queryForList("SELECT token_hash FROM refresh_token", String.class);
    }

    private List<UUID> outboxIds() {
        return jdbcTemplate.queryForList("SELECT id FROM outbox_message", UUID.class);
    }
}
