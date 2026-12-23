package com.simaomonteiro.internshiplogbook.auth;

import static com.simaomonteiro.internshiplogbook.jdbc.Timestamps.instant;
import static com.simaomonteiro.internshiplogbook.jdbc.Timestamps.utc;

import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// JdbcTemplate fica fora do @TenantId, por isso todas as consultas daqui filtram a escola a mao (decisao 11).
// A pesquisa pelo token, que nao tem escola, esta no TutorLinkLookup
@Component
class TutorLinkStore {

    private final JdbcTemplate jdbcTemplate;

    TutorLinkStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // bloqueia o tutor ate ao fim da transacao: dois pedidos de link em simultaneo nao deixam dois links ativos
    void lockTutor(long tenantId, long tutorId) {
        jdbcTemplate.queryForList("SELECT id FROM company_tutor WHERE tenant_id = ? AND id = ? FOR UPDATE",
                Long.class, tenantId, tutorId);
    }

    void revokeActive(long tenantId, long tutorId, Instant now) {
        jdbcTemplate.update("""
                        UPDATE tutor_link SET revoked_at = ?
                        WHERE tenant_id = ? AND tutor_id = ? AND revoked_at IS NULL AND expires_at > ?
                        """,
                utc(now), tenantId, tutorId, utc(now));
    }

    long insert(long tenantId, long tutorId, String tokenHash, Instant expiresAt, Instant createdAt) {
        return jdbcTemplate.queryForObject("""
                        INSERT INTO tutor_link (tenant_id, tutor_id, token_hash, expires_at, created_at)
                        VALUES (?, ?, ?, ?, ?)
                        RETURNING id
                        """,
                Long.class, tenantId, tutorId, tokenHash, utc(expiresAt), utc(createdAt));
    }

    Optional<Instant> lastCreatedAt(long tenantId, long tutorId) {
        return jdbcTemplate.query(
                        "SELECT max(created_at) AS created_at FROM tutor_link WHERE tenant_id = ? AND tutor_id = ?",
                        (rs, rowNum) -> instant(rs, "created_at"),
                        tenantId, tutorId)
                .stream()
                .filter(createdAt -> createdAt != null)
                .findFirst();
    }

    // um link que nao existe nesta escola conta como revogado
    boolean isRevoked(long tenantId, long linkId) {
        return jdbcTemplate.queryForList(
                        "SELECT revoked_at IS NOT NULL FROM tutor_link WHERE tenant_id = ? AND id = ?",
                        Boolean.class, tenantId, linkId)
                .stream()
                .findFirst()
                .orElse(true);
    }
}
