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

    public record FoundTutorLink(long id, long tenantId, long tutorId, String tutorEmail, Instant expiresAt,
                                 Instant revokedAt) {

        public boolean isUsableAt(Instant now) {
            return revokedAt == null && now.isBefore(expiresAt);
        }
    }

    private final JdbcTemplate jdbcTemplate;

    TutorLinkLookup(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // o join usa a FK composta, por isso o email e sempre o do tutor da mesma escola do link
    public Optional<FoundTutorLink> findByTokenHash(String tokenHash) {
        return jdbcTemplate.query("""
                        SELECT l.id, l.tenant_id, l.tutor_id, t.email, l.expires_at, l.revoked_at
                        FROM tutor_link l
                        JOIN company_tutor t ON t.tenant_id = l.tenant_id AND t.id = l.tutor_id
                        WHERE l.token_hash = ?
                        """,
                        (rs, rowNum) -> new FoundTutorLink(
                                rs.getLong("id"),
                                rs.getLong("tenant_id"),
                                rs.getLong("tutor_id"),
                                rs.getString("email"),
                                instant(rs, "expires_at"),
                                instant(rs, "revoked_at")),
                        tokenHash)
                .stream()
                .findFirst();
    }
}
