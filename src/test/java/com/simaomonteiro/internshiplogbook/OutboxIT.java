package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.simaomonteiro.internshiplogbook.auth.IssuedTutorLink;
import com.simaomonteiro.internshiplogbook.auth.TutorLinkService;
import com.simaomonteiro.internshiplogbook.company.CompanyTutorRepository;
import com.simaomonteiro.internshiplogbook.hours.HourEntry;
import com.simaomonteiro.internshiplogbook.hours.HourRegistryService;
import com.simaomonteiro.internshiplogbook.outbox.Outbox;
import com.simaomonteiro.internshiplogbook.outbox.OutboxJob;
import com.simaomonteiro.internshiplogbook.outbox.OutgoingEmail;
import com.simaomonteiro.internshiplogbook.security.TokenClaims;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(OutputCaptureExtension.class)
class OutboxIT extends IntegrationTest {

    // o relogio dos testes comeca na segunda-feira 14/09/2026
    static final LocalDate MONDAY = LocalDate.of(2026, 9, 14);
    static final List<Duration> DELAYS = List.of(
            Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30), Duration.ofHours(2), Duration.ofHours(6));

    @Autowired
    HourRegistryService service;

    @Autowired
    TutorLinkService tutorLinkService;

    @Autowired
    CompanyTutorRepository tutors;

    @Autowired
    Outbox outbox;

    @Autowired
    OutboxJob job;

    @Autowired
    PlatformTransactionManager transactionManager;

    long schoolA;
    long schoolB;
    long anaId;
    long anaInternship;
    long rita;
    long ritaLink;
    long brunoInternship;
    long marta;

    @BeforeEach
    void data() {
        schoolA = insertSchool("Escola A");
        anaId = insertIntern(schoolA, "Ana Silva", "ana@escola-a.pt", "palavra-passe-da-ana");
        long carla = insertSupervisor(schoolA, "Carla Sousa", "carla@escola-a.pt", "palavra-passe-da-carla");
        long companyA = insertCompany(schoolA, "Oficina Lda");
        rita = insertTutor(schoolA, companyA, "Rita Gomes", "rita@oficina.pt");
        anaInternship = insertInternship(schoolA, anaId, carla, rita, companyA,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 300);
        ritaLink = insertTutorLink(schoolA, rita);

        schoolB = insertSchool("Escola B");
        long bruno = insertIntern(schoolB, "Bruno Costa", "bruno@escola-b.pt", "palavra-passe-do-bruno");
        long diogo = insertSupervisor(schoolB, "Diogo Reis", "diogo@escola-b.pt", "palavra-passe-do-diogo");
        long companyB = insertCompany(schoolB, "Loja SA");
        marta = insertTutor(schoolB, companyB, "Marta Pinto", "marta@loja.pt");
        brunoInternship = insertInternship(schoolB, bruno, diogo, marta, companyB,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 400);
    }

    @Test
    void rejectAndReverseRecordOutboxRowInTheSameTransaction() {
        long toReject = submittedRegistry(MONDAY);
        long toReverse = submittedRegistry(MONDAY.minusDays(1));
        asTenant(schoolA, () -> service.approve(rita, ritaLink, toReverse));

        // a transacao falha depois da mudanca de estado: nao fica a mudanca nem a linha do outbox
        assertThatThrownBy(() -> inFailingTransaction(() -> service.reject(rita, ritaLink, toReject, "Saída às 16:00.")))
                .hasMessage("falha depois da mudanca de estado");
        assertThatThrownBy(() -> inFailingTransaction(() -> service.reverse(rita, toReverse, "Era terça-feira.")))
                .hasMessage("falha depois da mudanca de estado");
        assertThat(outboxCount()).isZero();
        assertThat(status(toReject)).isEqualTo("SUBMITTED");
        assertThat(status(toReverse)).isEqualTo("APPROVED");

        asTenant(schoolA, () -> service.reject(rita, ritaLink, toReject, "Saída às 16:00."));
        asTenant(schoolA, () -> service.reverse(rita, toReverse, "Era terça-feira."));

        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT tenant_id, type, status, attempts, payload ->> 'registryId' AS registry_id,
                       payload ->> 'internshipId' AS internship_id, payload ->> 'workDate' AS work_date,
                       payload ->> 'reason' AS reason
                FROM outbox_message ORDER BY type
                """);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).containsEntry("tenant_id", schoolA)
                .containsEntry("type", "REGISTRY_REJECTED")
                .containsEntry("status", "PENDING")
                .containsEntry("attempts", 0)
                .containsEntry("registry_id", String.valueOf(toReject))
                .containsEntry("internship_id", String.valueOf(anaInternship))
                .containsEntry("work_date", "2026-09-14")
                .containsEntry("reason", "Saída às 16:00.");
        assertThat(rows.get(1)).containsEntry("type", "REGISTRY_REVERSED")
                .containsEntry("registry_id", String.valueOf(toReverse))
                .containsEntry("work_date", "2026-09-13")
                .containsEntry("reason", "Era terça-feira.");
    }

    @Test
    void registryEmailsGoToTheInternEmailReadWhenSending() {
        long rejected = submittedRegistry(MONDAY);
        asTenant(schoolA, () -> service.reject(rita, ritaLink, rejected, "Saída às 16:00."));
        // o estagiario muda de email depois da rejeicao e antes do envio
        jdbcTemplate.update("UPDATE intern SET email = 'ana.silva@escola-a.pt' WHERE id = ?", anaId);

        assertThat(job.sendPending()).isEqualTo(1);

        assertThat(EMAILS.sent()).hasSize(1);
        OutgoingEmail email = EMAILS.sent().getFirst();
        assertThat(email.to()).isEqualTo("ana.silva@escola-a.pt");
        assertThat(email.subject()).isEqualTo("Registo de horas rejeitado");
        assertThat(email.body()).contains("Olá Ana Silva", "14/09/2026", "Motivo: Saída às 16:00.");
        assertThat(jdbcTemplate.queryForMap("SELECT status, sent_at FROM outbox_message"))
                .containsEntry("status", "SENT")
                .extractingByKey("sent_at").isNotNull();
    }

    @Test
    void tutorLinkRowSendsEmailWithLinkThatOpensSessionAndRevokesPreviousLink() {
        IssuedTutorLink previous = issue(schoolB, marta);
        assertThat(sessionStatus(previous.token())).isEqualTo(HttpStatus.OK);
        UUID id = outbox.tutorLink(schoolB, marta);

        assertThat(job.sendPending()).isEqualTo(1);

        assertThat(EMAILS.sent()).hasSize(1);
        OutgoingEmail email = EMAILS.sent().getFirst();
        assertThat(email.outboxId()).isEqualTo(id);
        assertThat(email.to()).isEqualTo("marta@loja.pt");
        assertThat(email.subject()).isEqualTo("Link para validar as horas dos estagiários");
        assertThat(email.body()).contains("Olá Marta Pinto", "http://localhost:8080/validar#token=",
                "O link é válido até 21/09/2026 às 10:00");

        ResponseEntity<LoginResponse> session = session(tokenIn(email));
        assertThat(session.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(decode(session.getBody().accessToken()).<Number>getClaim(TokenClaims.TENANT_ID).longValue())
                .isEqualTo(schoolB);
        assertThat(sessionStatus(previous.token())).as("o link anterior deixa de abrir").isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM outbox_message WHERE id = ?", String.class, id))
                .isEqualTo("SENT");
    }

    @Test
    void outboxNeverContainsTheTokenBeforeOrAfterSending() {
        String current = issue(schoolA, rita).token();
        CLOCK.advance(Duration.ofMinutes(16));
        api().post()
                .uri("/api/auth/tutor/new-link")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("token", current))
                .retrieve()
                .toBodilessEntity();

        // antes do envio ainda nao ha token: o payload e so o id do tutor
        assertThat(jdbcTemplate.queryForObject("SELECT payload::TEXT FROM outbox_message", String.class))
                .isEqualTo("{\"tutorId\": " + rita + "}");

        // a primeira tentativa cria o link e falha no envio; a segunda cria outro e envia-o
        EMAILS.failWhen(email -> true);
        job.sendPending();
        EMAILS.failWhen(email -> false);
        CLOCK.advance(Duration.ofMinutes(1));
        job.sendPending();

        List<String> tokens = new ArrayList<>(List.of(current));
        EMAILS.attempted().forEach(email -> tokens.add(tokenIn(email)));
        assertThat(tokens).hasSize(3).doesNotHaveDuplicates();
        assertThat(sessionStatus(tokens.getLast())).isEqualTo(HttpStatus.OK);

        // cada linha inteira, com todas as colunas, como texto
        List<String> rows = jdbcTemplate.queryForList("SELECT m::TEXT FROM outbox_message m", String.class);
        assertThat(rows).hasSize(1);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM outbox_message", String.class)).isEqualTo("SENT");
        for (String token : tokens) {
            assertThat(rows).noneMatch(row -> row.contains(token));
        }
    }

    @Test
    void failureDelaysTheRowAndTheSixthFailureMarksItFailed(CapturedOutput output) {
        UUID id = outbox.registryRejected(schoolA, 1, anaInternship, MONDAY, "Saída às 16:00.");
        EMAILS.failWhen(email -> true);

        for (int failure = 1; failure <= DELAYS.size(); failure++) {
            Instant failedAt = CLOCK.instant();
            assertThat(job.sendPending()).isZero();
            assertThat(EMAILS.attempted()).hasSize(failure);
            Map<String, Object> row = outboxRow(id);
            assertThat(row).containsEntry("status", "PENDING").containsEntry("attempts", failure);
            assertThat((String) row.get("last_error")).contains("SMTP indisponivel");
            Duration delay = DELAYS.get(failure - 1);
            assertThat(nextAttemptAt(id)).isEqualTo(failedAt.plus(delay));

            // antes da hora, o job nao lhe toca
            CLOCK.advance(delay.minusSeconds(1));
            job.sendPending();
            assertThat(EMAILS.attempted()).hasSize(failure);
            CLOCK.advance(Duration.ofSeconds(1));
        }

        assertThat(job.sendPending()).isZero();
        assertThat(EMAILS.attempted()).hasSize(6);
        assertThat(outboxRow(id)).containsEntry("status", "FAILED").containsEntry("attempts", 6);
        assertThat(output.getAll()).contains("passou a FAILED depois de 6 tentativas: linha " + id);

        CLOCK.advance(Duration.ofDays(1));
        job.sendPending();
        assertThat(EMAILS.attempted()).as("uma linha FAILED nao volta a ser tentada").hasSize(6);
    }

    @Test
    void twoSimultaneousRunsNeverSendTheSameRowTwice() throws Exception {
        Set<UUID> ids = new HashSet<>();
        for (int i = 0; i < 80; i++) {
            ids.add(outbox.registryRejected(schoolA, i, anaInternship, MONDAY, "Motivo " + i));
        }
        // cada envio demora, para as duas execucoes estarem de certeza a enviar ao mesmo tempo
        EMAILS.delay(Duration.ofMillis(20));

        CountDownLatch start = new CountDownLatch(1);
        List<Integer> sentByRun;
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> runs = List.of(
                    executor.submit(() -> {
                        start.await();
                        return job.sendPending();
                    }),
                    executor.submit(() -> {
                        start.await();
                        return job.sendPending();
                    }));
            start.countDown();
            sentByRun = new ArrayList<>();
            for (Future<Integer> run : runs) {
                sentByRun.add(run.get());
            }
        }

        assertThat(sentByRun).containsExactlyInAnyOrder(50, 30);
        List<UUID> sent = EMAILS.sent().stream().map(OutgoingEmail::outboxId).toList();
        assertThat(sent).hasSize(80).doesNotHaveDuplicates();
        assertThat(Set.copyOf(sent)).isEqualTo(ids);
        assertThat(jdbcTemplate.queryForList("SELECT DISTINCT status FROM outbox_message", String.class))
                .containsExactly("SENT");
    }

    @Test
    void aFailingRowDoesNotStopTheOthers() {
        UUID smtpFails = outbox.registryRejected(schoolA, 1, anaInternship, MONDAY, "Motivo");
        // um estagio da escola B numa linha da escola A: com a escola A na sessao, o estagio nao se encontra
        UUID otherSchool = outbox.registryRejected(schoolA, 2, brunoInternship, MONDAY, "Motivo");
        UUID bruno = outbox.registryReversed(schoolB, 3, brunoInternship, MONDAY, "Motivo");
        UUID ritaLinkRow = outbox.tutorLink(schoolA, rita);
        EMAILS.failWhen(email -> email.to().equals("ana@escola-a.pt"));

        assertThat(job.sendPending()).isEqualTo(2);

        assertThat(EMAILS.sent()).extracting(OutgoingEmail::to).containsExactlyInAnyOrder("bruno@escola-b.pt", "rita@oficina.pt");
        assertThat(outboxRow(bruno)).containsEntry("status", "SENT");
        assertThat(outboxRow(ritaLinkRow)).containsEntry("status", "SENT");
        assertThat(outboxRow(smtpFails)).containsEntry("status", "PENDING").containsEntry("attempts", 1);
        assertThat(outboxRow(otherSchool)).containsEntry("status", "PENDING").containsEntry("attempts", 1);
        assertThat((String) outboxRow(otherSchool).get("last_error")).contains("O estágio " + brunoInternship + " não existe");
    }

    private void inFailingTransaction(Runnable action) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        asTenant(schoolA, () -> transaction.execute(status -> {
            action.run();
            throw new IllegalStateException("falha depois da mudanca de estado");
        }));
    }

    private long submittedRegistry(LocalDate date) {
        long id = asTenant(schoolA, () -> service.create(anaId, anaInternship,
                new HourEntry(date, LocalTime.of(9, 0), LocalTime.of(17, 0), 0))).getId();
        asTenant(schoolA, () -> service.submit(anaId, anaInternship, id));
        return id;
    }

    private IssuedTutorLink issue(long tenantId, long tutorId) {
        return tutorLinkService.issue(asTenant(tenantId, () -> tutors.findById(tutorId).orElseThrow()));
    }

    private ResponseEntity<LoginResponse> session(String token) {
        return api().post()
                .uri("/api/auth/tutor/session")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("token", token))
                .retrieve()
                .toEntity(LoginResponse.class);
    }

    private HttpStatusCode sessionStatus(String token) {
        return api().post()
                .uri("/api/auth/tutor/session")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("token", token))
                .retrieve()
                .toBodilessEntity()
                .getStatusCode();
    }

    private String status(long registryId) {
        return jdbcTemplate.queryForObject("SELECT status FROM hour_registry WHERE id = ?", String.class, registryId);
    }

    private long outboxCount() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM outbox_message", Long.class);
    }

    private Map<String, Object> outboxRow(UUID id) {
        return jdbcTemplate.queryForMap("SELECT status, attempts, last_error FROM outbox_message WHERE id = ?", id);
    }

    private Instant nextAttemptAt(UUID id) {
        return jdbcTemplate.queryForObject("SELECT next_attempt_at FROM outbox_message WHERE id = ?",
                OffsetDateTime.class, id).toInstant();
    }
}
