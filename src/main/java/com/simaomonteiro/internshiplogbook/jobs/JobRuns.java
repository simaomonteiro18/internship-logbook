package com.simaomonteiro.internshiplogbook.jobs;

import static com.simaomonteiro.internshiplogbook.jdbc.Timestamps.utc;

import java.time.Instant;
import java.time.LocalDate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// grava na transacao de quem chama, para a marca e o trabalho do job ficarem juntos: se o trabalho falhar, o rollback
// desfaz a marca e a escola volta a ser tentada. JdbcTemplate fica fora do @TenantId, por isso a escola vai a mao
@Component
class JobRuns {

    private final JdbcTemplate jdbcTemplate;

    JobRuns(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // false quando a escola ja foi tratada nesse periodo. Com outra transacao a gravar a mesma marca, o ON CONFLICT
    // espera pelo fim dela: so uma das duas grava
    boolean claim(String job, LocalDate periodStart, long tenantId, Instant now) {
        return jdbcTemplate.update("""
                        INSERT INTO job_run (job, period_start, tenant_id, completed_at)
                        VALUES (?, ?, ?, ?)
                        ON CONFLICT (job, period_start, tenant_id) DO NOTHING
                        """,
                job, periodStart, tenantId, utc(now)) == 1;
    }
}
