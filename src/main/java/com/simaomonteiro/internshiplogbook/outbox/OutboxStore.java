package com.simaomonteiro.internshiplogbook.outbox;

import static com.simaomonteiro.internshiplogbook.jdbc.Timestamps.utc;

import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// o resultado de cada envio. JdbcTemplate fica fora do @TenantId, por isso todas as consultas daqui filtram a escola a mao
@Component
class OutboxStore {

    private final JdbcTemplate jdbcTemplate;

    OutboxStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    void markSent(long tenantId, UUID id, Instant sentAt) {
        jdbcTemplate.update("""
                        UPDATE outbox_message SET status = 'SENT', sent_at = ?
                        WHERE tenant_id = ? AND id = ? AND status = 'PENDING'
                        """,
                utc(sentAt), tenantId, id);
    }

    void retryLater(long tenantId, UUID id, int attempts, Instant nextAttemptAt, String error) {
        jdbcTemplate.update("""
                        UPDATE outbox_message SET attempts = ?, next_attempt_at = ?, last_error = ?
                        WHERE tenant_id = ? AND id = ? AND status = 'PENDING'
                        """,
                attempts, utc(nextAttemptAt), error, tenantId, id);
    }

    void markFailed(long tenantId, UUID id, int attempts, String error) {
        jdbcTemplate.update("""
                        UPDATE outbox_message SET status = 'FAILED', attempts = ?, last_error = ?
                        WHERE tenant_id = ? AND id = ? AND status = 'PENDING'
                        """,
                attempts, error, tenantId, id);
    }
}
