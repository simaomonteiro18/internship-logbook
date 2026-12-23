package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;

import com.simaomonteiro.internshiplogbook.jobs.ReminderJob;
import com.simaomonteiro.internshiplogbook.outbox.Outbox;
import com.simaomonteiro.internshiplogbook.outbox.OutboxJob;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class ReminderJobIT extends IntegrationTest {

    // o relogio dos testes comeca na segunda-feira 14/09/2026
    static final LocalDate MONDAY = LocalDate.of(2026, 9, 14);

    @Autowired
    ReminderJob job;

    @Autowired
    Outbox outbox;

    @Autowired
    OutboxJob outboxJob;

    long schoolA;
    long schoolB;
    long rita;
    long paulo;
    long sofia;
    long marta;
    long anaInternship;
    long joaoInternship;
    long inesInternship;
    long brunoInternship;

    @BeforeEach
    void data() {
        schoolA = insertSchool("Escola A");
        long carla = insertSupervisor(schoolA, "Carla Sousa", "carla@escola-a.pt", "palavra-passe-da-carla");
        long oficina = insertCompany(schoolA, "Oficina Lda");
        rita = insertTutor(schoolA, oficina, "Rita Gomes", "rita@oficina.pt");
        paulo = insertTutor(schoolA, oficina, "Paulo Dias", "paulo@oficina.pt");
        sofia = insertTutor(schoolA, oficina, "Sofia Lopes", "sofia@oficina.pt");
        anaInternship = internship(schoolA, "Ana Silva", "ana@escola-a.pt", carla, rita, oficina);
        joaoInternship = internship(schoolA, "Joao Matos", "joao@escola-a.pt", carla, paulo, oficina);
        inesInternship = internship(schoolA, "Ines Rocha", "ines@escola-a.pt", carla, sofia, oficina);

        schoolB = insertSchool("Escola B");
        long diogo = insertSupervisor(schoolB, "Diogo Reis", "diogo@escola-b.pt", "palavra-passe-do-diogo");
        long loja = insertCompany(schoolB, "Loja SA");
        marta = insertTutor(schoolB, loja, "Marta Pinto", "marta@loja.pt");
        brunoInternship = internship(schoolB, "Bruno Costa", "bruno@escola-b.pt", diogo, marta, loja);
    }

    @Test
    void recordsTutorLinkOnlyForTutorsWithSubmittedRegistries() {
        insertRegistry(schoolA, anaInternship, MONDAY, "SUBMITTED");
        insertRegistry(schoolA, anaInternship, MONDAY.minusDays(1), "SUBMITTED");
        insertRegistry(schoolA, anaInternship, MONDAY.minusDays(2), "APPROVED");
        // o Paulo so tem registos que nao esperam por ele, e a Sofia nao tem nenhum
        insertRegistry(schoolA, joaoInternship, MONDAY, "DRAFT");
        insertRegistry(schoolA, joaoInternship, MONDAY.minusDays(1), "APPROVED");
        insertRegistry(schoolA, joaoInternship, MONDAY.minusDays(2), "REJECTED");
        insertRegistry(schoolA, joaoInternship, MONDAY.minusDays(3), "REVERSED");

        assertThat(job.recordReminders()).isTrue();

        List<Map<String, Object>> rows = tutorLinkRows();
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst())
                .containsEntry("tutor_id", rita)
                .containsEntry("status", "PENDING")
                .containsEntry("attempts", 0);
        assertThat(jdbcTemplate.queryForObject("SELECT created_at FROM outbox_message", OffsetDateTime.class).toInstant())
                .isEqualTo(START);

        // o lembrete e um link novo: o job do outbox envia-o ao tutor
        assertThat(outboxJob.sendPending()).isEqualTo(1);
        assertThat(EMAILS.sentTo("rita@oficina.pt")).hasSize(1);
        assertThat(tokenIn(EMAILS.sentTo("rita@oficina.pt").getFirst())).isNotBlank();
    }

    @Test
    void tutorWithPendingTutorLinkDoesNotGetAnother() {
        insertRegistry(schoolA, anaInternship, MONDAY, "SUBMITTED");
        insertRegistry(schoolA, joaoInternship, MONDAY, "SUBMITTED");
        // a Rita ja tem um link a caminho; o do Paulo ja foi enviado e nao conta
        outbox.tutorLink(schoolA, rita);
        outbox.tutorLink(schoolA, paulo);
        jdbcTemplate.update("UPDATE outbox_message SET status = 'SENT', sent_at = created_at "
                + "WHERE (payload ->> 'tutorId')::BIGINT = ?", paulo);

        job.recordReminders();

        assertThat(tutorLinkRows()).extracting(row -> row.get("tutor_id") + " " + row.get("status"))
                .containsExactlyInAnyOrder(rita + " PENDING", paulo + " SENT", paulo + " PENDING");
    }

    @Test
    void jobDoesNothingWhenAnotherConnectionHoldsTheLock(CapturedOutput output) throws Exception {
        insertRegistry(schoolA, anaInternship, MONDAY, "SUBMITTED");
        insertRegistry(schoolB, brunoInternship, MONDAY, "SUBMITTED");

        // uma ligacao fora do pool da aplicacao, como a de outra instancia
        try (Connection other = POSTGRES.createConnection("")) {
            assertThat(advisory(other, "SELECT pg_try_advisory_lock(?)", ReminderJob.LOCK_KEY)).isTrue();

            assertThat(job.recordReminders()).isFalse();
            assertThat(tutorLinkRows()).isEmpty();
            assertThat(jobRuns()).isEmpty();
            assertThat(output).contains("Lembretes nao corridos: outra instancia tem o lock " + ReminderJob.LOCK_KEY);

            assertThat(advisory(other, "SELECT pg_advisory_unlock(?)", ReminderJob.LOCK_KEY)).isTrue();
        }

        // com o lock livre, o job corre, e no fim liberta-o
        assertThat(job.recordReminders()).isTrue();
        assertThat(tutorLinkRows()).hasSize(2);
        try (Connection other = POSTGRES.createConnection("")) {
            assertThat(advisory(other, "SELECT pg_try_advisory_lock(?)", ReminderJob.LOCK_KEY)).isTrue();
        }
    }

    @Test
    void aSchoolWithAnErrorDoesNotStopTheOthers(CapturedOutput output) {
        insertRegistry(schoolA, anaInternship, MONDAY, "SUBMITTED");
        insertRegistry(schoolA, joaoInternship, MONDAY, "SUBMITTED");
        insertRegistry(schoolB, brunoInternship, MONDAY, "SUBMITTED");
        // a escola A vem primeiro; a linha da Rita grava-se, a do Paulo rebenta, e a transacao da escola A desfaz as duas
        failOutboxInsertsFor(paulo);
        try {
            assertThat(job.recordReminders()).isTrue();
        } finally {
            stopFailing();
        }

        assertThat(tutorLinkRows()).extracting(row -> row.get("tutor_id")).containsExactly(marta);
        assertThat(jobRuns()).containsExactly(schoolB + " 2026-09-18");
        assertThat(output)
                .contains("Erro nos lembretes da escola " + schoolA)
                .contains("falha da escola A (teste)")
                .contains("Lembretes gravados na escola " + schoolA + ": nenhum, por erro")
                .contains("Lembretes gravados na escola " + schoolB + ": 1");
    }

    @Test
    void eachRowHasTheTenantIdOfTheTutorsSchool(CapturedOutput output) {
        insertRegistry(schoolA, anaInternship, MONDAY, "SUBMITTED");
        insertRegistry(schoolA, inesInternship, MONDAY, "SUBMITTED");
        insertRegistry(schoolB, brunoInternship, MONDAY, "SUBMITTED");

        job.recordReminders();

        assertThat(tutorLinkRows()).extracting(row -> row.get("tutor_id") + "@" + row.get("tenant_id"))
                .containsExactlyInAnyOrder(rita + "@" + schoolA, sofia + "@" + schoolA, marta + "@" + schoolB);
        assertThat(output)
                .contains("Lembretes gravados na escola " + schoolA + ": 2")
                .contains("Lembretes gravados na escola " + schoolB + ": 1");
    }

    @Test
    void twoRunsInTheSameWeekRecordRemindersOnlyOnce(CapturedOutput output) {
        insertRegistry(schoolA, anaInternship, MONDAY, "SUBMITTED");
        insertRegistry(schoolB, brunoInternship, MONDAY, "SUBMITTED");

        job.recordReminders();
        assertThat(tutorLinkRows()).hasSize(2);
        // o outbox ja enviou os lembretes: sem linhas PENDING, so o job_run trava a segunda execucao
        markAllSent();

        // domingo as 23h30 em Lisboa, ainda na mesma semana
        CLOCK.set(Instant.parse("2026-09-20T22:30:00Z"));
        job.recordReminders();

        assertThat(tutorLinkRows()).hasSize(2);
        assertThat(jobRuns()).containsExactlyInAnyOrder(schoolA + " 2026-09-18", schoolB + " 2026-09-18");
        assertThat(output)
                .contains("Lembretes gravados na escola " + schoolA + ": nenhum, ja tratada nesta semana")
                .contains("Lembretes gravados na escola " + schoolB + ": nenhum, ja tratada nesta semana");
    }

    @Test
    void aSchoolThatFailedIsTreatedInTheNextRunAndTreatedSchoolsAreNot() {
        insertRegistry(schoolA, anaInternship, MONDAY, "SUBMITTED");
        insertRegistry(schoolA, joaoInternship, MONDAY, "SUBMITTED");
        insertRegistry(schoolB, brunoInternship, MONDAY, "SUBMITTED");
        failOutboxInsertsFor(paulo);
        try {
            job.recordReminders();
        } finally {
            stopFailing();
        }
        // a marca da escola A saiu com o rollback; a da escola B ficou
        assertThat(jobRuns()).containsExactly(schoolB + " 2026-09-18");
        markAllSent();

        CLOCK.advance(Duration.ofHours(1));
        job.recordReminders();

        assertThat(tutorLinkRows()).extracting(row -> row.get("tutor_id") + " " + row.get("status"))
                .containsExactlyInAnyOrder(marta + " SENT", rita + " PENDING", paulo + " PENDING");
        assertThat(jobRuns()).containsExactlyInAnyOrder(schoolA + " 2026-09-18", schoolB + " 2026-09-18");
    }

    @Test
    void remindersAreRecordedAgainTheNextWeek() {
        insertRegistry(schoolA, anaInternship, MONDAY, "SUBMITTED");
        job.recordReminders();
        markAllSent();

        // segunda-feira as 0h30 em Lisboa, que em UTC ainda e domingo: a semana e a de Lisboa
        CLOCK.set(Instant.parse("2026-09-20T23:30:00Z"));
        job.recordReminders();

        assertThat(tutorLinkRows()).extracting(row -> row.get("tutor_id") + " " + row.get("status"))
                .containsExactly(rita + " SENT", rita + " PENDING");
        // a escola B, sem registos SUBMITTED, tambem fica tratada em cada semana, com zero lembretes
        assertThat(jobRuns()).containsExactlyInAnyOrder(schoolA + " 2026-09-18", schoolA + " 2026-09-25",
                schoolB + " 2026-09-18", schoolB + " 2026-09-25");
    }

    // um erro na base de dados ao gravar a linha deste tutor, para a escola dele falhar a meio da transacao
    private void failOutboxInsertsFor(long tutorId) {
        jdbcTemplate.execute("""
                CREATE FUNCTION fail_for_tutor() RETURNS TRIGGER AS $$
                BEGIN
                    IF (NEW.payload ->> 'tutorId')::BIGINT = %d THEN
                        RAISE EXCEPTION 'falha da escola A (teste)';
                    END IF;
                    RETURN NEW;
                END $$ LANGUAGE plpgsql
                """.formatted(tutorId));
        jdbcTemplate.execute("CREATE TRIGGER fail_for_tutor BEFORE INSERT ON outbox_message "
                + "FOR EACH ROW EXECUTE FUNCTION fail_for_tutor()");
    }

    private void stopFailing() {
        jdbcTemplate.execute("DROP TRIGGER fail_for_tutor ON outbox_message");
        jdbcTemplate.execute("DROP FUNCTION fail_for_tutor()");
    }

    private void markAllSent() {
        jdbcTemplate.update("UPDATE outbox_message SET status = 'SENT', sent_at = created_at WHERE status = 'PENDING'");
    }

    private List<String> jobRuns() {
        return jdbcTemplate.queryForList(
                "SELECT tenant_id || ' ' || period_start FROM job_run WHERE job = 'REMINDERS' ORDER BY tenant_id, period_start",
                String.class);
    }

    private long internship(long tenantId, String name, String email, long supervisorId, long tutorId, long companyId) {
        long intern = insertIntern(tenantId, name, email, "palavra-passe");
        return insertInternship(tenantId, intern, supervisorId, tutorId, companyId,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 300);
    }

    private void insertRegistry(long tenantId, long internshipId, LocalDate workDate, String status) {
        jdbcTemplate.update("""
                        INSERT INTO hour_registry (tenant_id, internship_id, work_date, start_time, end_time,
                                                   break_minutes, status, created_at, updated_at)
                        VALUES (?, ?, ?, '09:00', '17:00', 60, ?, now(), now())
                        """,
                tenantId, internshipId, workDate, status);
    }

    private List<Map<String, Object>> tutorLinkRows() {
        return jdbcTemplate.queryForList("""
                SELECT tenant_id, (payload ->> 'tutorId')::BIGINT AS tutor_id, status, attempts
                FROM outbox_message WHERE type = 'TUTOR_LINK' ORDER BY created_at, tutor_id
                """);
    }

    private static boolean advisory(Connection connection, String sql, long key) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, key);
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return rs.getBoolean(1);
            }
        }
    }
}
