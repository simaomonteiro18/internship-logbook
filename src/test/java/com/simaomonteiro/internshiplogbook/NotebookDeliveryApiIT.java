package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.simaomonteiro.internshiplogbook.outbox.OutboxJob;
import com.simaomonteiro.internshiplogbook.outbox.OutgoingEmail;
import com.simaomonteiro.internshiplogbook.storage.NotebookStorage;
import com.simaomonteiro.internshiplogbook.storage.NotebookStorageException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import software.amazon.awssdk.core.sync.RequestBody;

@ExtendWith(OutputCaptureExtension.class)
class NotebookDeliveryApiIT extends NotebookDeliveryTestBase {

    @Autowired
    OutboxJob outboxJob;

    @Autowired
    NotebookStorage storage;

    // condicoes

    // "hoje" e o dia em Lisboa: as 23:30 UTC de 17/09 ja e dia 18/09 em Lisboa (horario de verao)
    @Test
    void beforeTheLastDayGives409AndOnTheLastDayInLisbonGives201() {
        CLOCK.set(Instant.parse("2026-09-17T22:30:00Z"));
        ana = loginAna();
        ResponseEntity<Map<String, Object>> early = deliver();
        assertThat(early.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(early.getBody().get("detail"))
                .isEqualTo("O caderno só pode ser entregue a partir do último dia do estágio, 18/09/2026.");
        assertThat(deliveryRows()).isEmpty();
        assertThat(keys()).isEmpty();

        CLOCK.set(Instant.parse("2026-09-17T23:30:00Z"));
        ana = loginAna();
        assertThat(deliver().getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void somethingMissingGives409WithTheList() {
        insertRegistry("2026-09-04", "SUBMITTED");
        insertRegistry("2026-09-08", "REJECTED");
        insertRegistry("2026-09-09", "DRAFT");
        jdbcTemplate.update("UPDATE weekly_activity SET description_html = '<p><br></p>' WHERE week_start = '2026-09-07'");
        jdbcTemplate.update("UPDATE notebook_final_section SET self_assessment_html = ''");

        ResponseEntity<Map<String, Object>> response = deliver();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().get("detail")).isEqualTo("O caderno ainda não pode ser entregue: há coisas em falta.");
        assertThat(response.getBody().get("missing")).isEqualTo(Map.of(
                "submittedDates", List.of("2026-09-04"),
                "rejectedDates", List.of("2026-09-08"),
                "drafts", 1,
                "weeksWithoutDescription", List.of("2026-09-07"),
                "companyDescription", false,
                "selfAssessment", true));
        assertThat(deliveryRows()).isEmpty();
        assertThat(outboxCount()).isZero();
        assertThat(keys()).isEmpty();
    }

    // o defice de horas e so um aviso: o caderno da Ana tem 7h30 aprovadas e o estagio exige 100
    @Test
    void hoursShortfallIsOnlyAWarningAndDoesNotStopTheDelivery() {
        assertThat(missingPage()).containsExactly("PRÉ-VISUALIZAÇÃO", "O que falta", "Nada em falta.",
                "Faltam 92 h 30 min aprovadas para as 100 exigidas.");

        assertThat(deliver().getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(PdfText.all(file(keys().getFirst()))).doesNotContain("Faltam");
    }

    @Test
    void warningDisappearsWhenTheApprovedHoursReachTheRequiredOnes() {
        jdbcTemplate.update("UPDATE hour_registry SET break_minutes = 30");
        jdbcTemplate.update("UPDATE internship SET required_hours = 9");
        assertThat(missingPage()).contains("Faltam 1 h aprovadas para as 9 exigidas.");

        jdbcTemplate.update("UPDATE internship SET required_hours = 8");
        assertThat(missingPage()).as("exatamente as horas exigidas")
                .containsExactly("PRÉ-VISUALIZAÇÃO", "O que falta", "Nada em falta.");
    }

    // entrega

    @Test
    void completeNotebookIsDeliveredAsVersion1WithTheHashOfTheStoredFile() {
        ResponseEntity<Map<String, Object>> response = deliver();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(keys()).singleElement().asString()
                .matches("schools/" + schoolA + "/internships/" + internship + "/[0-9a-f-]{36}\\.pdf");
        String key = keys().getFirst();
        byte[] pdf = file(key);
        assertThat(response.getBody()).containsOnlyKeys("version", "deliveredAt", "sha256")
                .containsEntry("version", 1)
                .containsEntry("deliveredAt", LAST_DAY.toString())
                .containsEntry("sha256", sha256Hex(pdf));
        assertThat(deliveryRows()).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("tenant_id", schoolA)
                .containsEntry("internship_id", internship)
                .containsEntry("version", 1)
                .containsEntry("s3_key", key)
                .containsEntry("sha256", sha256Hex(pdf))
                .containsEntry("size_bytes", (long) pdf.length)
                .containsEntry("template_version", jarTemplateSha256())
                .containsEntry("status", "ENTREGUE"));
        assertThat(PdfText.all(pdf)).contains("Ana Conceição", "02/09/2026", "Trabalho da semana", "Cumpri")
                .doesNotContain("PRÉ-VISUALIZAÇÃO", "O que falta");
    }

    @Test
    void deliveryRecordsTwoEmailsWithVersionDateAndHash() {
        String sha256 = (String) deliver().getBody().get("sha256");

        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT tenant_id, type, status, payload ->> 'recipient' AS recipient, payload ->> 'version' AS version,
                       payload ->> 'deliveredAt' AS delivered_at, payload ->> 'sha256' AS sha256
                FROM outbox_message ORDER BY payload ->> 'recipient'
                """);
        assertThat(rows).hasSize(2).allSatisfy(row -> assertThat(row)
                .containsEntry("tenant_id", schoolA)
                .containsEntry("type", "NOTEBOOK_DELIVERED")
                .containsEntry("status", "PENDING")
                .containsEntry("version", "1")
                .containsEntry("delivered_at", LAST_DAY.toString())
                .containsEntry("sha256", sha256));
        assertThat(rows).extracting(row -> row.get("recipient")).containsExactly("INTERN", "SUPERVISOR");

        assertThat(outboxJob.sendPending()).isEqualTo(2);
        assertThat(EMAILS.sent()).extracting(OutgoingEmail::to)
                .containsExactlyInAnyOrder("ana@escola-a.pt", "carla@escola-a.pt");
        assertThat(EMAILS.sent()).allSatisfy(email -> {
            assertThat(email.subject()).isEqualTo("Caderno de estágio entregue (versão 1)");
            assertThat(email.body()).contains("Ana Conceição", "Versão: 1", "18/09/2026 às 10:00", sha256);
        });
    }

    // bloqueio

    @Test
    void afterTheDeliveryWritesGive409AndReadsContinue() {
        delivered();
        // um rascunho posto diretamente na base de dados: sem o bloqueio, todas as operacoes abaixo eram aceites
        long draft = insertRegistry("2026-09-10", "DRAFT");
        String base = "/api/internships/" + internship;
        Map<String, Object> hours = Map.of("workDate", "2026-09-11", "startTime", "09:00", "endTime", "17:00", "breakMinutes", 0);
        Map<String, Object> week = Map.of("descriptionHtml", "<p>Outro</p>", "reflectionHtml", "");
        Map<String, Object> section = Map.of("companyDescriptionHtml", "<p>Outra</p>", "selfAssessmentHtml", "");

        assertLocked(call(HttpMethod.PUT, ana, base + "/weekly-activities/2026-09-07", week).toEntity(OBJECT));
        assertLocked(call(HttpMethod.PUT, ana, base + "/final-section", section).toEntity(OBJECT));
        assertLocked(call(HttpMethod.POST, ana, base + "/hour-registries", hours).toEntity(OBJECT));
        assertLocked(call(HttpMethod.PUT, ana, base + "/hour-registries/" + draft, hours).toEntity(OBJECT));
        assertLocked(call(HttpMethod.POST, ana, base + "/hour-registries/" + draft + "/submit", null).toEntity(OBJECT));
        assertLocked(call(HttpMethod.DELETE, ana, base + "/hour-registries/" + draft, null).toEntity(OBJECT));
        assertLocked(deliver());

        assertThat(jdbcTemplate.queryForList("SELECT status FROM hour_registry ORDER BY work_date", String.class))
                .containsExactly("APPROVED", "DRAFT");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM weekly_activity WHERE description_html LIKE '%Outro%'",
                Integer.class)).isZero();
        assertThat(keys()).as("a entrega recusada nem chega ao upload").hasSize(1);
        for (String path : List.of("/weekly-activities", "/final-section", "/hour-registries", "/hours-summary",
                "/notebook/preview", "/notebook/deliveries")) {
            assertThat(call(HttpMethod.GET, ana, base + path, null).toEntity(byte[].class).getStatusCode())
                    .as(path).isEqualTo(HttpStatus.OK);
        }
    }

    @Test
    void reversalGives409WhileTheNotebookIsLockedAndWorksAfterTheReopening() {
        long approved = jdbcTemplate.queryForObject("SELECT id FROM hour_registry", Long.class);
        String rita = tutorToken();
        delivered();
        List<Map<String, Object>> before = jdbcTemplate.queryForList("SELECT * FROM hour_registry");
        int emailsBefore = outboxCount();

        ResponseEntity<Map<String, Object>> refused = reverse(approved, rita);

        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(refused.getBody().get("detail"))
                .isEqualTo("O caderno foi entregue. Contacta o professor acompanhante.");
        assertThat(jdbcTemplate.queryForList("SELECT * FROM hour_registry")).isEqualTo(before);
        assertThat(outboxCount()).as("o estagiario nao recebe aviso de reversao").isEqualTo(emailsBefore);

        assertThat(reopen(internship, carla, Map.of("reason", "Dia errado")).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(reverse(approved, rita).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(jdbcTemplate.queryForMap("SELECT * FROM hour_registry"))
                .containsEntry("status", "REVERSED")
                .containsEntry("reversed_by", tutorA);
    }

    // reabertura

    @Test
    void reopenedNotebookIsEditedAndDeliveredAsVersion2() {
        delivered();
        String firstKey = keys().getFirst();
        byte[] first = file(firstKey);

        assertThat(reopen(internship, carla, Map.of("reason", " Falta a autoavaliação. ")).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(jdbcTemplate.queryForMap("SELECT * FROM notebook_reopening"))
                .containsEntry("tenant_id", schoolA)
                .containsEntry("internship_id", internship)
                .containsEntry("delivery_id", deliveryRows().getFirst().get("id"))
                .containsEntry("reopened_by", carlaId)
                .containsEntry("reason", "Falta a autoavaliação.");
        assertThat(reopen(internship, carla, Map.of("reason", "Outra vez")).getStatusCode())
                .as("ja esta reaberto").isEqualTo(HttpStatus.CONFLICT);

        assertThat(call(HttpMethod.PUT, ana, "/api/internships/" + internship + "/final-section",
                Map.of("companyDescriptionHtml", "<p>Oficina</p>", "selfAssessmentHtml", "<p>Texto corrigido</p>"))
                .toBodilessEntity().getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<Map<String, Object>> second = deliver();

        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(second.getBody()).containsEntry("version", 2);
        assertThat(deliveryRows()).extracting(row -> row.get("version") + " " + row.get("status"))
                .containsExactly("1 SUBSTITUIDO", "2 ENTREGUE");
        assertThat(keys()).hasSize(2).contains(firstKey);
        assertThat(file(firstKey)).isEqualTo(first);
        assertThat(PdfText.all(file((String) deliveryRows().get(1).get("s3_key")))).contains("Texto corrigido");
        assertThat(outboxCount()).isEqualTo(4);
        // a versao nova volta a bloquear
        assertLocked(deliver());

        List<Map<String, Object>> asIntern = call(HttpMethod.GET, ana, internPath(internship), null).body(LIST);
        assertThat(asIntern).hasSize(2);
        assertThat(asIntern.get(0)).containsOnlyKeys("version", "status", "deliveredAt", "sha256")
                .containsEntry("version", 1).containsEntry("status", "SUBSTITUIDO").containsEntry("sha256", sha256Hex(first));
        assertThat(asIntern.get(1)).containsEntry("version", 2).containsEntry("status", "ENTREGUE");
        assertThat(call(HttpMethod.GET, carla, supervisorPath(internship), null).body(LIST)).isEqualTo(asIntern);
    }

    @Test
    void onlyTheSupervisorOfTheInternshipReopens() {
        insertSupervisor(schoolA, "Duarte Reis", "duarte@escola-a.pt", "palavra-passe-do-duarte");
        String duarte = accessToken("supervisor", "duarte@escola-a.pt", "palavra-passe-do-duarte");
        Map<String, String> reason = Map.of("reason", "Corrigir");

        assertThat(reopen(internship, carla, reason).getStatusCode()).as("por entregar").isEqualTo(HttpStatus.CONFLICT);
        delivered();

        assertThat(reopen(internship, duarte, reason).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(reopen(internship, ana, reason).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(reopen(internship, tutorToken(), reason).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        for (Map<String, String> invalid : List.of(Map.<String, String>of(), Map.of("reason", "  "),
                Map.of("reason", "a".repeat(1001)))) {
            assertThat(reopen(internship, carla, invalid).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        }
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM notebook_reopening", Integer.class)).isZero();

        // o mesmo professor tambem nao ve nem descarrega o caderno
        assertThat(status(duarte, supervisorPath(internship))).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(status(duarte, supervisorPath(internship) + "/1/pdf")).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // descarga

    @Test
    void internAndSupervisorDownloadTheStoredBytes() {
        delivered();
        byte[] stored = file(keys().getFirst());

        for (ResponseEntity<byte[]> response : List.of(
                download(ana, internPath(internship) + "/1/pdf"),
                download(carla, supervisorPath(internship) + "/1/pdf"))) {
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isEqualTo(stored);
            assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PDF);
            assertThat(response.getHeaders().get(HttpHeaders.CONTENT_DISPOSITION))
                    .containsExactly("attachment; filename=\"caderno-" + internship + "-v1.pdf\"");
        }
        assertThat(status(ana, internPath(internship) + "/2/pdf")).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(status(carla, supervisorPath(internship) + "/2/pdf")).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void fileChangedOrDeletedInTheBucketGives500WithoutTheBytes(CapturedOutput output) {
        delivered();
        String key = keys().getFirst();
        s3.putObject(request -> request.bucket(BUCKET).key(key), RequestBody.fromString("%PDF adulterado"));

        ResponseEntity<byte[]> changed = download(ana, internPath(internship) + "/1/pdf");

        Object deliveryId = deliveryRows().getFirst().get("id");
        assertThat(changed.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(new String(changed.getBody(), StandardCharsets.UTF_8)).doesNotContain("%PDF", "adulterado");
        assertThat(output.getOut().lines().filter(line -> line.contains("ERROR")))
                .anyMatch(line -> line.contains("entrega " + deliveryId + " foi alterado"));

        s3.deleteObject(request -> request.bucket(BUCKET).key(key));
        assertThat(status(carla, supervisorPath(internship) + "/1/pdf")).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(output.getOut()).contains("entrega " + deliveryId + " nao existe no S3");
    }

    // isolamento e papeis

    @Test
    void anotherSchoolAndAnotherInternGet404() {
        delivered();
        long schoolB = insertSchool("Escola B");
        insertIntern(schoolB, "Bruno Costa", "bruno@escola-b.pt", "palavra-passe-do-bruno");
        insertSupervisor(schoolB, "Diogo Reis", "diogo@escola-b.pt", "palavra-passe-do-diogo");
        insertIntern(schoolA, "Rui Lopes", "rui@escola-a.pt", "palavra-passe-do-rui");
        String bruno = accessToken("intern", "bruno@escola-b.pt", "palavra-passe-do-bruno");
        String diogo = accessToken("supervisor", "diogo@escola-b.pt", "palavra-passe-do-diogo");
        String rui = accessToken("intern", "rui@escola-a.pt", "palavra-passe-do-rui");

        for (String intern : List.of(bruno, rui)) {
            assertThat(deliver(internship, intern).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(status(intern, internPath(internship))).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(status(intern, internPath(internship) + "/1/pdf")).isEqualTo(HttpStatus.NOT_FOUND);
        }
        assertThat(status(diogo, supervisorPath(internship))).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(status(diogo, supervisorPath(internship) + "/1/pdf")).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(reopen(internship, diogo, Map.of("reason", "Corrigir")).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // /api/internships/** continua so para o estagiario, mesmo para o professor do estagio
    @Test
    void eachPathIsOnlyForItsRole() {
        delivered();
        String rita = tutorToken();

        for (String token : List.of(carla, rita)) {
            assertThat(deliver(internship, token).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(status(token, internPath(internship))).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(status(token, internPath(internship) + "/1/pdf")).isEqualTo(HttpStatus.FORBIDDEN);
        }
        for (String token : List.of(ana, rita)) {
            assertThat(status(token, supervisorPath(internship))).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(status(token, supervisorPath(internship) + "/1/pdf")).isEqualTo(HttpStatus.FORBIDDEN);
        }
    }

    // garantias da base de dados e do bucket

    @Test
    void databaseRefusesTwoCurrentDeliveriesAndAnInvalidHash() {
        insertDelivery(1, "chave-1", "a".repeat(64), "ENTREGUE");

        assertThatThrownBy(() -> insertDelivery(2, "chave-2", "a".repeat(64), "ENTREGUE"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_notebook_delivery_internship_entregue");
        assertThatThrownBy(() -> insertDelivery(1, "chave-2", "a".repeat(64), "SUBSTITUIDO"))
                .hasMessageContaining("uk_notebook_delivery_internship_version");
        assertThatThrownBy(() -> insertDelivery(2, "chave-1", "a".repeat(64), "SUBSTITUIDO"))
                .hasMessageContaining("uk_notebook_delivery_s3_key");
        assertThatThrownBy(() -> insertDelivery(2, "chave-2", "A".repeat(64), "SUBSTITUIDO"))
                .hasMessageContaining("ck_notebook_delivery_sha256");

        insertDelivery(2, "chave-2", "a".repeat(64), "SUBSTITUIDO");
    }

    @Test
    void storedFileIsNeverReplaced() {
        storage.put("teste/caderno.pdf", new byte[] {1});

        assertThatThrownBy(() -> storage.put("teste/caderno.pdf", new byte[] {2}))
                .isInstanceOf(NotebookStorageException.class);

        assertThat(file("teste/caderno.pdf")).containsExactly(1);
    }

    private void insertDelivery(int version, String key, String sha256, String status) {
        jdbcTemplate.update("""
                INSERT INTO notebook_delivery
                    (tenant_id, internship_id, version, s3_key, sha256, size_bytes, template_version, status, delivered_at)
                VALUES (?, ?, ?, ?, ?, 1000, 'default-v1', ?, now())
                """, schoolA, internship, version, key, sha256, status);
    }

    private List<String> missingPage() {
        byte[] preview = download(ana, "/api/internships/" + internship + "/notebook/preview").getBody();
        return PdfText.pages(preview).get(1).lines().map(String::strip).filter(line -> !line.isEmpty()).toList();
    }

    private ResponseEntity<Map<String, Object>> reverse(long registryId, String token) {
        return call(HttpMethod.POST, token, "/api/tutor/hour-registries/" + registryId + "/reverse",
                Map.of("reason", "Dia errado")).toEntity(OBJECT);
    }

    private static void assertLocked(ResponseEntity<Map<String, Object>> response) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().get("detail")).isEqualTo(LOCKED);
    }

    private ResponseEntity<byte[]> download(String token, String path) {
        return call(HttpMethod.GET, token, path, null).toEntity(byte[].class);
    }

    private Object status(String token, String path) {
        return download(token, path).getStatusCode();
    }
}
