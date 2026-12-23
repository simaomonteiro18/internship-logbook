package com.simaomonteiro.internshiplogbook.crosstenant;

import static com.simaomonteiro.internshiplogbook.jdbc.Timestamps.instant;
import static com.simaomonteiro.internshiplogbook.jdbc.Timestamps.utc;

import com.simaomonteiro.internshiplogbook.auth.Role;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// o pedido de refresh e o logout chegam sem access token valido, por isso ainda nao ha escola na sessao (ver package-info)
@Component
public class RefreshTokenStore {

    public record StoredRefreshToken(long id, long tenantId, long userId, Role role, Instant sessionStartedAt,
                                     Instant expiresAt, Instant usedAt, Instant revokedAt) {
    }

    private final JdbcTemplate jdbcTemplate;

    RefreshTokenStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insert(String tokenHash, long tenantId, long userId, Role role, Instant sessionStartedAt,
                       Instant expiresAt, Instant createdAt) {
        jdbcTemplate.update("""
                        INSERT INTO refresh_token
                            (tenant_id, user_id, role, token_hash, session_started_at, expires_at, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """,
                tenantId, userId, role.name(), tokenHash,
                utc(sessionStartedAt), utc(expiresAt), utc(createdAt));
    }

    // FOR UPDATE: um segundo refresh com o mesmo token espera pelo primeiro e ve-o ja usado
    public Optional<StoredRefreshToken> findByHashForUpdate(String tokenHash) {
        return jdbcTemplate.query("""
                        SELECT id, tenant_id, user_id, role, session_started_at, expires_at, used_at, revoked_at
                        FROM refresh_token
                        WHERE token_hash = ?
                        FOR UPDATE
                        """,
                        RefreshTokenStore::map, tokenHash)
                .stream()
                .findFirst();
    }

    public void markUsed(long id, Instant usedAt) {
        jdbcTemplate.update("UPDATE refresh_token SET used_at = ? WHERE id = ?", utc(usedAt), id);
    }

    public void revokeAllOf(long userId, Role role, Instant revokedAt) {
        jdbcTemplate.update(
                "UPDATE refresh_token SET revoked_at = ? WHERE user_id = ? AND role = ? AND revoked_at IS NULL",
                utc(revokedAt), userId, role.name());
    }

    public void revokeByHash(String tokenHash, Instant revokedAt) {
        jdbcTemplate.update(
                "UPDATE refresh_token SET revoked_at = ? WHERE token_hash = ? AND revoked_at IS NULL",
                utc(revokedAt), tokenHash);
    }

    private static StoredRefreshToken map(ResultSet rs, int rowNum) throws SQLException {
        return new StoredRefreshToken(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getLong("user_id"),
                Role.valueOf(rs.getString("role")),
                instant(rs, "session_started_at"),
                instant(rs, "expires_at"),
                instant(rs, "used_at"),
                instant(rs, "revoked_at"));
    }
}
