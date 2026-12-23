package com.simaomonteiro.internshiplogbook.jobs;

import com.simaomonteiro.internshiplogbook.hours.HourRegistryRepository;
import com.simaomonteiro.internshiplogbook.hours.HourRegistryStatus;
import com.simaomonteiro.internshiplogbook.outbox.Outbox;
import com.simaomonteiro.internshiplogbook.tenant.TenantScope;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// lembrete semanal (decisao 5): uma linha TUTOR_LINK para cada tutor com registos por validar. O email sai pelo job do
// outbox, com um link novo. Corre sem pedido nem JWT, por isso define ele proprio a escola de cada passo (decisao 1)
@Component
public class ReminderJob {

    public static final long LOCK_KEY = 5_100_001L;

    private static final Logger log = LoggerFactory.getLogger(ReminderJob.class);

    private final AdvisoryLock lock;
    private final JdbcTemplate jdbcTemplate;
    private final HourRegistryRepository registries;
    private final Outbox outbox;
    private final TransactionTemplate transaction;

    ReminderJob(AdvisoryLock lock, JdbcTemplate jdbcTemplate, HourRegistryRepository registries, Outbox outbox,
                PlatformTransactionManager transactionManager) {
        this.lock = lock;
        this.jdbcTemplate = jdbcTemplate;
        this.registries = registries;
        this.outbox = outbox;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Scheduled(cron = "${reminders.cron}", zone = "Europe/Lisbon")
    void scheduled() {
        recordReminders();
    }

    // devolve false quando outra instancia ja esta a correr o job
    public boolean recordReminders() {
        boolean ran = lock.runExclusively(LOCK_KEY, this::allSchools);
        if (!ran) {
            log.info("Lembretes nao corridos: outra instancia tem o lock {}", LOCK_KEY);
        }
        return ran;
    }

    private void allSchools() {
        // null quando a escola deu erro
        Map<Long, Integer> recorded = new LinkedHashMap<>();
        for (long schoolId : schoolIds()) {
            try {
                recorded.put(schoolId, TenantScope.call(schoolId,
                        () -> transaction.execute(status -> remindTutors(schoolId))));
            } catch (RuntimeException e) {
                recorded.put(schoolId, null);
                log.error("Erro nos lembretes da escola {}: nenhum lembrete gravado nessa escola", schoolId, e);
            }
        }
        recorded.forEach((schoolId, count) -> {
            if (count != null) {
                log.info("Lembretes gravados na escola {}: {}", schoolId, count);
            } else {
                log.warn("Lembretes gravados na escola {}: nenhum, por erro", schoolId);
            }
        });
    }

    // a tabela school nao tem tenant_id. JdbcTemplate porque sem escola na sessao o Hibernate nao abre sessao
    private List<Long> schoolIds() {
        return jdbcTemplate.queryForList("SELECT id FROM school ORDER BY id", Long.class);
    }

    // os tutores vem de uma consulta com @TenantId, por isso sao todos da escola deste passo
    private int remindTutors(long schoolId) {
        int recorded = 0;
        for (long tutorId : registries.findTutorIdsByStatus(HourRegistryStatus.SUBMITTED)) {
            if (outbox.tutorLinkUnlessPending(schoolId, tutorId)) {
                recorded++;
            }
        }
        return recorded;
    }
}
