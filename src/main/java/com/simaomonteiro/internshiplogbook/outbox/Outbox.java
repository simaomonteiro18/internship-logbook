package com.simaomonteiro.internshiplogbook.outbox;

import static com.simaomonteiro.internshiplogbook.jdbc.Timestamps.utc;

import com.simaomonteiro.internshiplogbook.auth.Role;
import com.simaomonteiro.internshiplogbook.outbox.OutboxPayloads.NotebookDelivered;
import com.simaomonteiro.internshiplogbook.outbox.OutboxPayloads.RegistryNotice;
import com.simaomonteiro.internshiplogbook.outbox.OutboxPayloads.TutorLink;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

// grava as linhas na transacao de quem chama (o JdbcTemplate usa a mesma ligacao da transacao JPA ou JDBC em curso):
// ou ficam a linha e a mudanca de estado, ou nenhuma (decisao 5). O tenant_id vem de uma entidade lida com a escola
// da sessao, ou da linha do link do tutor, nunca do pedido. JdbcTemplate fica fora do @TenantId, por isso as
// consultas daqui filtram a escola a mao
@Component
public class Outbox {

    private final JdbcTemplate jdbcTemplate;
    private final JsonMapper json;
    private final Clock clock;

    Outbox(JdbcTemplate jdbcTemplate, JsonMapper json, Clock clock) {
        this.jdbcTemplate = jdbcTemplate;
        this.json = json;
        this.clock = clock;
    }

    public UUID tutorLink(long tenantId, long tutorId) {
        return enqueue(tenantId, OutboxMessageType.TUTOR_LINK, new TutorLink(tutorId));
    }

    public UUID registryRejected(long tenantId, long registryId, long internshipId, LocalDate workDate, String reason) {
        return enqueue(tenantId, OutboxMessageType.REGISTRY_REJECTED,
                new RegistryNotice(registryId, internshipId, workDate, reason));
    }

    public UUID registryReversed(long tenantId, long registryId, long internshipId, LocalDate workDate, String reason) {
        return enqueue(tenantId, OutboxMessageType.REGISTRY_REVERSED,
                new RegistryNotice(registryId, internshipId, workDate, reason));
    }

    public void notebookDelivered(long tenantId, long deliveryId, long internshipId, int version, Instant deliveredAt,
                                  String sha256) {
        for (Role recipient : List.of(Role.INTERN, Role.SUPERVISOR)) {
            enqueue(tenantId, OutboxMessageType.NOTEBOOK_DELIVERED,
                    new NotebookDelivered(deliveryId, internshipId, recipient, version, deliveredAt, sha256));
        }
    }

    // uma linha PENDING conta seja qual for a idade: o tutor ja tem um link a caminho
    public boolean tutorLinkRequestedSince(long tenantId, long tutorId, Instant since) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
                        SELECT EXISTS (
                            SELECT 1 FROM outbox_message
                            WHERE tenant_id = ? AND type = 'TUTOR_LINK' AND (payload ->> 'tutorId')::BIGINT = ?
                              AND (status = 'PENDING' OR created_at > ?))
                        """,
                Boolean.class, tenantId, tutorId, utc(since)));
    }

    // o lembrete semanal (decisao 5). Bloqueia o tutor como o pedido de link novo (TutorLinkService), por isso os dois
    // nunca deixam duas linhas PENDING do mesmo tutor. Tem de correr numa transacao, que guarda o bloqueio ate ao fim
    public boolean tutorLinkUnlessPending(long tenantId, long tutorId) {
        jdbcTemplate.queryForList("SELECT id FROM company_tutor WHERE tenant_id = ? AND id = ? FOR UPDATE",
                Long.class, tenantId, tutorId);
        boolean pending = Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
                        SELECT EXISTS (
                            SELECT 1 FROM outbox_message
                            WHERE tenant_id = ? AND type = 'TUTOR_LINK' AND (payload ->> 'tutorId')::BIGINT = ?
                              AND status = 'PENDING')
                        """,
                Boolean.class, tenantId, tutorId));
        if (pending) {
            return false;
        }
        tutorLink(tenantId, tutorId);
        return true;
    }

    private UUID enqueue(long tenantId, OutboxMessageType type, Object payload) {
        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        jdbcTemplate.update("""
                        INSERT INTO outbox_message (id, tenant_id, type, payload, status, attempts, next_attempt_at, created_at)
                        VALUES (?, ?, ?, ?::JSONB, 'PENDING', 0, ?, ?)
                        """,
                id, tenantId, type.name(), json.writeValueAsString(payload), utc(now), utc(now));
        return id;
    }
}
