package com.simaomonteiro.internshiplogbook.crosstenant;

import static com.simaomonteiro.internshiplogbook.jdbc.Timestamps.utc;

import com.simaomonteiro.internshiplogbook.outbox.OutboxMessageType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// o job do outbox corre sem pedido nem JWT, e reserva linhas de todas as escolas (ver package-info). O que vem a
// seguir corre ja com a escola de cada linha
@Component
public class OutboxReservation {

    public record ReservedOutboxMessage(UUID id, long tenantId, OutboxMessageType type, String payload, int attempts) {
    }

    private final JdbcTemplate jdbcTemplate;

    OutboxReservation(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // uma so instrucao, fora de qualquer transacao, por isso o commit e imediato. SKIP LOCKED: duas execucoes em
    // simultaneo nunca escolhem a mesma linha. Adiar o next_attempt_at e o que a mantem reservada depois do commit,
    // enquanto o email e enviado fora da transacao; se a instancia cair a meio, a linha volta a ser escolhida depois
    // de reservedUntil
    public List<ReservedOutboxMessage> reserve(int limit, Instant now, Instant reservedUntil) {
        return jdbcTemplate.query("""
                        UPDATE outbox_message m
                        SET next_attempt_at = ?
                        FROM (SELECT id FROM outbox_message
                              WHERE status = 'PENDING' AND next_attempt_at <= ?
                              ORDER BY next_attempt_at, created_at
                              LIMIT ?
                              FOR UPDATE SKIP LOCKED) reserved
                        WHERE m.id = reserved.id
                        RETURNING m.id, m.tenant_id, m.type, m.payload::TEXT AS payload, m.attempts
                        """,
                        (rs, rowNum) -> new ReservedOutboxMessage(
                                rs.getObject("id", UUID.class),
                                rs.getLong("tenant_id"),
                                OutboxMessageType.valueOf(rs.getString("type")),
                                rs.getString("payload"),
                                rs.getInt("attempts")),
                        utc(reservedUntil), utc(now), limit);
    }
}
