package com.simaomonteiro.internshiplogbook.crosstenant;

import static com.simaomonteiro.internshiplogbook.jdbc.Timestamps.utc;

import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// o job da limpeza corre sem pedido nem JWT, e apaga linhas de todas as escolas (ver package-info). A tutor_link nao
// esta aqui de proposito: o validated_via_link_id dos registos aponta para ela (decisao 5)
@Component
public class ExpiredRowsCleanup {

    private final JdbcTemplate jdbcTemplate;

    ExpiredRowsCleanup(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public int deleteRefreshTokensExpiredBefore(Instant limit) {
        return jdbcTemplate.update("DELETE FROM refresh_token WHERE expires_at < ?", utc(limit));
    }

    // so as SENT: as FAILED ficam para alguem as acompanhar, e as PENDING ainda vao ser enviadas
    public int deleteOutboxMessagesSentBefore(Instant limit) {
        return jdbcTemplate.update("DELETE FROM outbox_message WHERE status = 'SENT' AND sent_at < ?", utc(limit));
    }
}
