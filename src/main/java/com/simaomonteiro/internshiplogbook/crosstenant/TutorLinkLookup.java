package com.simaomonteiro.internshiplogbook.crosstenant;

import static com.simaomonteiro.internshiplogbook.jdbc.Timestamps.instant;

import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// o tutor abre a sessao e pede um link novo so com o token do link, sem JWT, por isso ainda nao ha escola na sessao
// (ver package-info)
@Component
public class TutorLinkLookup {

    public record FoundTutorLink(long id, long tenantId, long tutorId, Instant expiresAt, Instant revokedAt) {

        public boolean isUsableAt(Instant now) {
            return revokedAt == null && now.isBefore(expiresAt);
        }
    }

    private final JdbcTemplate jdbcTemplate;

    TutorLinkLookup(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<FoundTutorLink> findByTokenHash(String tokenHash) {
        return jdbcTemplate.query("""
                        SELECT id, tenant_id, tutor_id, expires_at, revoked_at
                        FROM tutor_link
                        WHERE token_hash = ?
                        """,
                        (rs, rowNum) -> new FoundTutorLink(
                                rs.getLong("id"),
                                rs.getLong("tenant_id"),
                                rs.getLong("tutor_id"),
                                instant(rs, "expires_at"),
                                instant(rs, "revoked_at")),
                        tokenHash)
                .stream()
                .findFirst();
    }
}
