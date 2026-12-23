package com.simaomonteiro.internshiplogbook.jobs;

import com.simaomonteiro.internshiplogbook.hours.HourRegistryRepository;
import com.simaomonteiro.internshiplogbook.hours.HourRegistryStatus;
import com.simaomonteiro.internshiplogbook.outbox.Outbox;
import com.simaomonteiro.internshiplogbook.tenant.TenantScope;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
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
    static final String JOB = "REMINDERS";
    static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

    private static final Logger log = LoggerFactory.getLogger(ReminderJob.class);

    private final AdvisoryLock lock;
    private final JobRuns jobRuns;
    private final JdbcTemplate jdbcTemplate;
    private final HourRegistryRepository registries;
    private final Outbox outbox;
    private final TransactionTemplate transaction;
    private final Clock clock;

    ReminderJob(AdvisoryLock lock, JobRuns jobRuns, JdbcTemplate jdbcTemplate, HourRegistryRepository registries,
                Outbox outbox, PlatformTransactionManager transactionManager, Clock clock) {
        this.lock = lock;
        this.jobRuns = jobRuns;
        this.jdbcTemplate = jdbcTemplate;
        this.registries = registries;
        this.outbox = outbox;
        this.transaction = new TransactionTemplate(transactionManager);
        this.clock = clock;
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
        Instant now = clock.instant();
        // a semana e a de Lisboa e nao a de UTC: em horario de verao, a segunda-feira as 0h30 em Lisboa ainda e domingo
        // em UTC. A marca leva a sexta-feira dessa semana, o dia em que o job corre
        LocalDate week = LocalDate.ofInstant(now, LISBON).with(DayOfWeek.FRIDAY);
        Map<Long, String> outcomes = new LinkedHashMap<>();
        for (long schoolId : schoolIds()) {
            try {
                OptionalInt recorded = TenantScope.call(schoolId,
                        () -> transaction.execute(status -> remindTutors(schoolId, week, now)));
                outcomes.put(schoolId, recorded.isPresent()
                        ? String.valueOf(recorded.getAsInt())
                        : "nenhum, ja tratada nesta semana");
            } catch (RuntimeException e) {
                outcomes.put(schoolId, "nenhum, por erro");
                log.error("Erro nos lembretes da escola {}: nenhum lembrete gravado nessa escola", schoolId, e);
            }
        }
        log.info("Lembretes da semana de {}", week);
        outcomes.forEach((schoolId, outcome) -> log.info("Lembretes gravados na escola {}: {}", schoolId, outcome));
    }

    // a tabela school nao tem tenant_id. JdbcTemplate porque sem escola na sessao o Hibernate nao abre sessao
    private List<Long> schoolIds() {
        return jdbcTemplate.queryForList("SELECT id FROM school ORDER BY id", Long.class);
    }

    // vazio quando a escola ja foi tratada nesta semana. A marca vem primeiro e na mesma transacao dos lembretes: ou
    // ficam as duas, ou nenhuma. Os tutores vem de uma consulta com @TenantId, por isso sao todos desta escola
    private OptionalInt remindTutors(long schoolId, LocalDate week, Instant now) {
        if (!jobRuns.claim(JOB, week, schoolId, now)) {
            return OptionalInt.empty();
        }
        int recorded = 0;
        for (long tutorId : registries.findTutorIdsByStatus(HourRegistryStatus.SUBMITTED)) {
            if (outbox.tutorLinkUnlessPending(schoolId, tutorId)) {
                recorded++;
            }
        }
        return OptionalInt.of(recorded);
    }
}
