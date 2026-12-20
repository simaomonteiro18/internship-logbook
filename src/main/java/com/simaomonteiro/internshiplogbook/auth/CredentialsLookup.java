package com.simaomonteiro.internshiplogbook.auth;

import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// consulta que atravessa escolas (a outra e o RefreshTokenStore): antes do login ainda nao ha tenant, por isso fica
// fora do filtro do Hibernate
@Component
class CredentialsLookup {

    record Credentials(long id, long tenantId, String passwordHash) {
    }

    private final JdbcTemplate jdbcTemplate;

    CredentialsLookup(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    Optional<Credentials> findByEmail(Role role, String email) {
        String sql = switch (role) {
            case INTERN -> "SELECT id, tenant_id, password_hash FROM intern WHERE email = ?";
            case SUPERVISOR -> "SELECT id, tenant_id, password_hash FROM school_supervisor WHERE email = ?";
        };
        return jdbcTemplate.query(sql,
                        (rs, rowNum) -> new Credentials(rs.getLong("id"), rs.getLong("tenant_id"), rs.getString("password_hash")),
                        email)
                .stream()
                .findFirst();
    }
}
