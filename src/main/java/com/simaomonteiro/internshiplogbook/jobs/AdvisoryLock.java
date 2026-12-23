package com.simaomonteiro.internshiplogbook.jobs;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// varias instancias nunca correm o mesmo job ao mesmo tempo (decisao 5). O lock e da sessao do PostgreSQL, por isso o
// unlock tem de correr na ligacao que o obteve: essa ligacao fica presa do inicio ao fim, e o trabalho do job usa
// outras. Se a instancia cair, a ligacao fecha e o PostgreSQL liberta o lock
@Component
class AdvisoryLock {

    private final JdbcTemplate jdbcTemplate;

    AdvisoryLock(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // devolve false, sem correr a acao, quando outra ligacao ja tem o lock
    boolean runExclusively(long key, Runnable action) {
        return Boolean.TRUE.equals(jdbcTemplate.execute((ConnectionCallback<Boolean>) connection -> {
            if (!call(connection, "SELECT pg_try_advisory_lock(?)", key)) {
                return false;
            }
            try {
                action.run();
            } finally {
                call(connection, "SELECT pg_advisory_unlock(?)", key);
            }
            return true;
        }));
    }

    private static boolean call(Connection connection, String sql, long key) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, key);
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return rs.getBoolean(1);
            }
        }
    }
}
