package com.simaomonteiro.internshiplogbook.crosstenant;

import com.simaomonteiro.internshiplogbook.auth.Role;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// antes do login ainda nao ha escola na sessao (ver package-info)
@Component
public class CredentialsLookup {

    public record Credentials(long id, long tenantId, String passwordHash) {
    }

    private final JdbcTemplate jdbcTemplate;

    CredentialsLookup(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<Credentials> findByEmail(Role role, String email) {
        String sql = switch (role) {
            case INTERN -> "SELECT id, tenant_id, password_hash FROM intern WHERE email = ?";
            case SUPERVISOR -> "SELECT id, tenant_id, password_hash FROM school_supervisor WHERE email = ?";
            case TUTOR -> throw new IllegalArgumentException("O tutor entra por link, sem palavra-passe");
        };
        return jdbcTemplate.query(sql,
                        (rs, rowNum) -> new Credentials(rs.getLong("id"), rs.getLong("tenant_id"), rs.getString("password_hash")),
                        email)
                .stream()
                .findFirst();
    }
}
