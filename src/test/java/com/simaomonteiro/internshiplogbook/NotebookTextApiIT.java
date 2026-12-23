package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.simaomonteiro.internshiplogbook.auth.IssuedTutorLink;
import com.simaomonteiro.internshiplogbook.auth.TutorLinkService;
import com.simaomonteiro.internshiplogbook.company.CompanyTutorRepository;
import com.simaomonteiro.internshiplogbook.notebook.NotebookFinalSectionRepository;
import com.simaomonteiro.internshiplogbook.notebook.NotebookFinalSectionService;
import com.simaomonteiro.internshiplogbook.notebook.WeeklyActivity;
import com.simaomonteiro.internshiplogbook.notebook.WeeklyActivityRepository;
import com.simaomonteiro.internshiplogbook.notebook.WeeklyActivityService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

class NotebookTextApiIT extends IntegrationTest {

    // o relogio dos testes comeca na segunda-feira 14/09/2026, as 10:00 em Lisboa; os estagios vao de 01/09 a 18/12
    static final String THIS_WEEK = "2026-09-14";
    static final String LAST_WEEK = "2026-09-07";

    static final String MALICIOUS = "<p style=\"color:red\" class=\"MsoNormal\">Texto <img src=\"http://169.254.169.254/\">"
            + "<script>alert('x')</script><span style=\"font-size:20pt\">colado</span></p>";

    record Week(String weekStart, String descriptionHtml, String reflectionHtml) {
    }

    record FinalSection(String companyDescriptionHtml, String selfAssessmentHtml) {
    }

    @Autowired
    WeeklyActivityService weeklyActivities;

    @Autowired
    NotebookFinalSectionService finalSections;

    @Autowired
    WeeklyActivityRepository activityRepository;

    @Autowired
    TutorLinkService tutorLinkService;

    @Autowired
    CompanyTutorRepository tutors;

    @Autowired
    NotebookFinalSectionRepository sectionRepository;

    long schoolA;
    long schoolB;
    long anaId;
    long ruiId;
    long tutorA;
    long brunoId;
    long anaInternship;
    long ruiInternship;
    long internshipInB;
    String ana;

    @BeforeEach
    void data() {
        schoolA = insertSchool("Escola A");
        schoolB = insertSchool("Escola B");

        anaId = insertIntern(schoolA, "Ana Silva", "ana@escola-a.pt", "palavra-passe-da-ana");
        ruiId = insertIntern(schoolA, "Rui Lopes", "rui@escola-a.pt", "palavra-passe-do-rui");
        long carla = insertSupervisor(schoolA, "Carla Sousa", "carla@escola-a.pt", "palavra-passe-da-carla");
        long companyA = insertCompany(schoolA, "Oficina Lda");
        tutorA = insertTutor(schoolA, companyA, "Rita Gomes", "rita@oficina.pt");
        anaInternship = insertInternship(schoolA, anaId, carla, tutorA, companyA,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 300);
        ruiInternship = insertInternship(schoolA, ruiId, carla, tutorA, companyA,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 300);

        brunoId = insertIntern(schoolB, "Bruno Costa", "bruno@escola-b.pt", "palavra-passe-do-bruno");
        long diogo = insertSupervisor(schoolB, "Diogo Reis", "diogo@escola-b.pt", "palavra-passe-do-diogo");
        long companyB = insertCompany(schoolB, "Loja SA");
        long tutorB = insertTutor(schoolB, companyB, "Marta Pinto", "marta@loja.pt");
        internshipInB = insertInternship(schoolB, brunoId, diogo, tutorB, companyB,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 400);

        ana = loginAna();
    }

    // semanas

    @Test
    void savesWeeksAndListsThemInOrder() {
        assertThat(putWeek(anaInternship, THIS_WEEK, "<p>Testes</p>", "").getStatusCode()).isEqualTo(HttpStatus.OK);
        // a semana de 31/08 so tem dias de estagio a partir de terca, 01/09, e e aceite
        assertThat(putWeek(anaInternship, "2026-08-31", "<p>Acolhimento</p>", "<p>Correu bem</p>").getStatusCode())
                .isEqualTo(HttpStatus.OK);
        ResponseEntity<Week> saved = putWeek(anaInternship, LAST_WEEK, "<ul><li>Montagem</li></ul>", "<p><b>Aprendi</b></p>");
        assertThat(saved.getBody()).isEqualTo(new Week(LAST_WEEK, "<ul><li>Montagem</li></ul>", "<p><b>Aprendi</b></p>"));

        Week[] weeks = getWeeks(anaInternship).getBody();

        assertThat(weeks).extracting(Week::weekStart).containsExactly("2026-08-31", LAST_WEEK, THIS_WEEK);
        assertThat(weeks[0]).isEqualTo(new Week("2026-08-31", "<p>Acolhimento</p>", "<p>Correu bem</p>"));
    }

    @Test
    void twoPutsForTheSameWeekLeaveOneRowWithTheLastContent() {
        putWeek(anaInternship, LAST_WEEK, "<p>Primeira versão</p>", "<p>Reflexão</p>");
        putWeek(anaInternship, LAST_WEEK, "<p>Primeira versão</p>", "<p>Reflexão</p>");
        assertThat(weekRows()).isEqualTo(1);

        Instant createdAt = timestamp("created_at");
        CLOCK.advance(Duration.ofMinutes(5));
        ResponseEntity<Week> last = putWeek(anaInternship, LAST_WEEK, "<p>Segunda versão</p>", "<p>Outra reflexão</p>");

        assertThat(last.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(weekRows()).isEqualTo(1);
        Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM weekly_activity");
        assertThat(row.get("description_html")).isEqualTo("<p>Segunda versão</p>");
        assertThat(row.get("reflection_html")).isEqualTo("<p>Outra reflexão</p>");
        assertThat(timestamp("created_at")).isEqualTo(createdAt);
        assertThat(timestamp("updated_at")).isEqualTo(createdAt.plus(Duration.ofMinutes(5)));
        assertThat(getWeeks(anaInternship).getBody())
                .containsExactly(new Week(LAST_WEEK, "<p>Segunda versão</p>", "<p>Outra reflexão</p>"));
    }

    // duas abas a gravar a mesma semana nova ao mesmo tempo: o PUT continua idempotente, sem 500 da UNIQUE
    @Test
    void simultaneousPutsForANewWeekLeaveOneRow() throws Exception {
        int requests = 8;
        CountDownLatch start = new CountDownLatch(1);
        List<Future<HttpStatusCode>> statuses = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(requests)) {
            for (int i = 0; i < requests; i++) {
                String description = "<p>Versão " + i + "</p>";
                statuses.add(executor.submit(() -> {
                    start.await();
                    return putWeek(anaInternship, LAST_WEEK, description, "").getStatusCode();
                }));
            }
            start.countDown();
            for (Future<HttpStatusCode> status : statuses) {
                assertThat(status.get()).isEqualTo(HttpStatus.OK);
            }
        }

        assertThat(weekRows()).isEqualTo(1);
    }

    @Test
    void invalidWeeksGive400() {
        assertThat(putWeekStatus("2026-09-08")).as("terca-feira").isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(putWeekStatus("2026-08-24")).as("semana toda antes do estagio").isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(putWeekStatus("2026-09-21")).as("semana futura").isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(putWeekStatus("2026-13-01")).as("data invalida").isEqualTo(HttpStatus.BAD_REQUEST);

        assertThat(weekRows()).isZero();
    }

    @Test
    void invalidWeekExplainsWhy() {
        assertThat(putWeek(anaInternship, "2026-09-08", "", "", ProblemDetail.class).getBody().getDetail())
                .isEqualTo("A semana tem de começar a uma segunda-feira.");
        assertThat(putWeek(anaInternship, "2026-09-21", "", "", ProblemDetail.class).getBody().getDetail())
                .isEqualTo("A semana não pode começar no futuro.");
    }

    @Test
    void weekAfterTheEndOfTheInternshipGives400() {
        CLOCK.set(Instant.parse("2027-01-04T10:00:00Z"));
        ana = loginAna();

        // o estagio acaba na sexta 18/12: a semana de 14/12 ainda tem dias dentro, a de 21/12 ja nao
        assertThat(putWeekStatus("2026-12-14")).isEqualTo(HttpStatus.OK);
        assertThat(putWeekStatus("2026-12-21")).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    // "hoje" e o dia em Lisboa: as 23:30 UTC de domingo 20/09 ja e segunda 21/09 em Lisboa (horario de verao)
    @Test
    void weekStartsInTheFutureByTheDateInLisbon() {
        CLOCK.set(Instant.parse("2026-09-20T22:30:00Z"));
        ana = loginAna();
        assertThat(putWeekStatus("2026-09-21")).as("domingo 23:30 em Lisboa").isEqualTo(HttpStatus.BAD_REQUEST);

        CLOCK.set(Instant.parse("2026-09-20T23:30:00Z"));
        // uma hora depois, o token anterior ja expirou
        ana = loginAna();
        assertThat(putWeekStatus("2026-09-21")).as("segunda 00:30 em Lisboa").isEqualTo(HttpStatus.OK);
    }

    @Test
    void databaseRefusesAWeekThatDoesNotStartOnMonday() {
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO weekly_activity
                    (tenant_id, internship_id, week_start, description_html, reflection_html, created_at, updated_at)
                VALUES (?, ?, DATE '2026-09-08', '', '', now(), now())
                """, schoolA, anaInternship))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_weekly_activity_week_start_monday");
    }

    // parte final

    @Test
    void finalSectionIsEmptyUntilWrittenAndThenKeepsOneRow() {
        assertThat(getFinalSection(anaInternship).getBody()).isEqualTo(new FinalSection("", ""));

        putFinalSection(anaInternship, "<p>Oficina de reparação</p>", "<p>Cumpri</p>");
        ResponseEntity<FinalSection> last = putFinalSection(anaInternship, "<p>Oficina de <b>reparação</b></p>",
                "<ul><li>Pontualidade</li></ul>");

        assertThat(last.getStatusCode()).isEqualTo(HttpStatus.OK);
        FinalSection expected = new FinalSection("<p>Oficina de <b>reparação</b></p>", "<ul><li>Pontualidade</li></ul>");
        assertThat(last.getBody()).isEqualTo(expected);
        assertThat(getFinalSection(anaInternship).getBody()).isEqualTo(expected);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM notebook_final_section", Integer.class)).isEqualTo(1);
    }

    // sanitizacao e limites

    @Test
    void storedTextNeverContainsImageScriptOrStyle() {
        ResponseEntity<Week> week = putWeek(anaInternship, LAST_WEEK, MALICIOUS, MALICIOUS);
        ResponseEntity<FinalSection> section = putFinalSection(anaInternship, MALICIOUS, MALICIOUS);

        assertThat(week.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(section.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<String> stored = jdbcTemplate.queryForList("""
                SELECT description_html FROM weekly_activity UNION ALL SELECT reflection_html FROM weekly_activity
                UNION ALL SELECT company_description_html FROM notebook_final_section
                UNION ALL SELECT self_assessment_html FROM notebook_final_section
                """, String.class);
        assertThat(stored).hasSize(4).allSatisfy(html -> {
            assertThat(html).isEqualTo("<p>Texto colado</p>");
            assertThat(html).doesNotContain("<img", "<script", "style=");
        });
        assertThat(week.getBody().descriptionHtml()).isEqualTo("<p>Texto colado</p>");
    }

    // o limite conta o HTML recebido: as tags contam (decisao 10)
    @Test
    void textAboveTheLimitGives400InEachOfTheFourFields() {
        assertThat(putWeek(anaInternship, LAST_WEEK, html(5001), "", String.class).getStatusCode())
                .as("descricao").isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(putWeek(anaInternship, LAST_WEEK, "", html(3001), String.class).getStatusCode())
                .as("reflexao").isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(putFinalSection(anaInternship, html(8001), "", String.class).getStatusCode())
                .as("caracterizacao da empresa").isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(putFinalSection(anaInternship, "", html(8001), String.class).getStatusCode())
                .as("autoavaliacao").isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(weekRows()).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM notebook_final_section", Integer.class)).isZero();

        assertThat(putWeek(anaInternship, LAST_WEEK, html(5000), html(3000), String.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(putFinalSection(anaInternship, html(8000), html(8000), String.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void missingFieldGives400InsteadOfErasingText() {
        putWeek(anaInternship, LAST_WEEK, "<p>Descrição</p>", "<p>Reflexão</p>");

        int status = api().put()
                .uri("/api/internships/{i}/weekly-activities/{w}", anaInternship, LAST_WEEK)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("descriptionHtml", "<p>Nova</p>"))
                .retrieve()
                .toBodilessEntity()
                .getStatusCode()
                .value();

        assertThat(status).isEqualTo(400);
        assertThat(jdbcTemplate.queryForObject("SELECT reflection_html FROM weekly_activity", String.class))
                .isEqualTo("<p>Reflexão</p>");
    }

    // acesso

    @Test
    void anotherInternsInternshipGives404() {
        asTenant(schoolA, () -> weeklyActivities.save(ruiId, ruiInternship, LocalDate.parse(LAST_WEEK), "<p>Do Rui</p>", ""));
        asTenant(schoolA, () -> finalSections.save(ruiId, ruiInternship, "<p>Do Rui</p>", ""));

        assertThat(putWeek(ruiInternship, LAST_WEEK, "<p>Da Ana</p>", "", String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(getStatus("/api/internships/{i}/weekly-activities", ruiInternship)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(putFinalSection(ruiInternship, "<p>Da Ana</p>", "", String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(getStatus("/api/internships/{i}/final-section", ruiInternship)).isEqualTo(HttpStatus.NOT_FOUND);

        assertThat(jdbcTemplate.queryForList("SELECT description_html FROM weekly_activity", String.class))
                .containsExactly("<p>Do Rui</p>");
        assertThat(jdbcTemplate.queryForList("SELECT company_description_html FROM notebook_final_section", String.class))
                .containsExactly("<p>Do Rui</p>");
    }

    // o texto e so do estagiario: o professor ve-o no caderno entregue, e o tutor nunca (decisao 10)
    @Test
    void supervisorAndTutorTokensGet403OnTheFourEndpoints() {
        putWeek(anaInternship, LAST_WEEK, "<p>Da Ana</p>", "");
        String carla = accessToken("supervisor", "carla@escola-a.pt", "palavra-passe-da-carla");
        String rita = tutorToken(schoolA, tutorA);

        for (String token : List.of(carla, rita)) {
            assertThat(nonInternRequests(token)).allSatisfy(response ->
                    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        }
    }

    // o sub do JWT do tutor e o id na tabela company_tutor; se o role nao fosse verificado, um tutor com o mesmo id
    // do estagiario passava pelo controller como se fosse o estagiario, porque o tenant_id tambem e o mesmo
    @Test
    void tutorWithTheSameIdAsTheInternNeitherReadsNorWritesTheText() {
        assertThat(tutorA).isEqualTo(anaId);
        putWeek(anaInternship, LAST_WEEK, "<p>Da Ana</p>", "<p>Reflexão da Ana</p>");
        putFinalSection(anaInternship, "<p>Empresa da Ana</p>", "<p>Autoavaliação da Ana</p>");
        List<Map<String, Object>> weeksBefore = jdbcTemplate.queryForList("SELECT * FROM weekly_activity ORDER BY id");
        List<Map<String, Object>> sectionsBefore = jdbcTemplate.queryForList("SELECT * FROM notebook_final_section ORDER BY id");

        String rita = tutorToken(schoolA, tutorA);
        // um minuto depois, uma gravacao que passasse mudava pelo menos o updated_at
        CLOCK.advance(Duration.ofMinutes(1));

        assertThat(nonInternRequests(rita)).allSatisfy(response -> {
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            // o 403 vem sem corpo: nada do texto da Ana sai na resposta
            assertThat(response.getBody()).isNullOrEmpty();
        });
        assertThat(jdbcTemplate.queryForList("SELECT * FROM weekly_activity ORDER BY id")).isEqualTo(weeksBefore);
        assertThat(jdbcTemplate.queryForList("SELECT * FROM notebook_final_section ORDER BY id")).isEqualTo(sectionsBefore);
    }

    // teste de fuga: pela API a Ana nao chega ao texto do Bruno, e pelos repositorios, com a escola A na sessao,
    // as linhas da escola B nem existem
    @Test
    void internOfSchoolADoesNotReachTextOfSchoolB() {
        WeeklyActivity brunoWeek = asTenant(schoolB, () -> weeklyActivities.save(brunoId, internshipInB,
                LocalDate.parse(LAST_WEEK), "<p>Do Bruno</p>", ""));
        asTenant(schoolB, () -> finalSections.save(brunoId, internshipInB, "<p>Do Bruno</p>", ""));

        assertThat(putWeek(internshipInB, LAST_WEEK, "<p>Da Ana</p>", "", String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(getStatus("/api/internships/{i}/weekly-activities", internshipInB)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(putFinalSection(internshipInB, "<p>Da Ana</p>", "", String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(getStatus("/api/internships/{i}/final-section", internshipInB)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(getWeeks(anaInternship).getBody()).isEmpty();
        assertThat(getFinalSection(anaInternship).getBody()).isEqualTo(new FinalSection("", ""));

        assertThat(asTenant(schoolA, () -> activityRepository.findById(brunoWeek.getId()))).isEmpty();
        assertThat(asTenant(schoolA, () -> activityRepository.findByInternshipIdOrderByWeekStartAsc(internshipInB))).isEmpty();
        assertThat(asTenant(schoolA, () -> sectionRepository.findByInternshipId(internshipInB))).isEmpty();
        assertThat(asTenant(schoolB, () -> activityRepository.findByInternshipIdOrderByWeekStartAsc(internshipInB)))
                .extracting(WeeklyActivity::getId).containsExactly(brunoWeek.getId());
        assertThat(asTenant(schoolB, () -> sectionRepository.findByInternshipId(internshipInB))).isPresent();
    }

    // os quatro endpoints do texto, com o token dado; o corpo vem como texto para se ver o que sai na resposta
    private List<ResponseEntity<String>> nonInternRequests(String token) {
        Map<String, String> week = Map.of("descriptionHtml", "<p>Do intruso</p>", "reflectionHtml", "");
        Map<String, String> section = Map.of("companyDescriptionHtml", "<p>Do intruso</p>", "selfAssessmentHtml", "");
        return List.of(
                request(HttpMethod.GET, "/api/internships/" + anaInternship + "/weekly-activities", token, null),
                request(HttpMethod.PUT, "/api/internships/" + anaInternship + "/weekly-activities/" + LAST_WEEK, token, week),
                request(HttpMethod.GET, "/api/internships/" + anaInternship + "/final-section", token, null),
                request(HttpMethod.PUT, "/api/internships/" + anaInternship + "/final-section", token, section));
    }

    private ResponseEntity<String> request(HttpMethod method, String uri, String token, Object body) {
        RestClient.RequestBodySpec spec = api().method(method)
                .uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        if (body != null) {
            spec.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        return spec.retrieve().toEntity(String.class);
    }

    private String tutorToken(long tenantId, long tutorId) {
        IssuedTutorLink link = tutorLinkService.issue(asTenant(tenantId, () -> tutors.findById(tutorId).orElseThrow()));
        ResponseEntity<LoginResponse> response = api().post()
                .uri("/api/auth/tutor/session")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("token", link.token()))
                .retrieve()
                .toEntity(LoginResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody().accessToken();
    }

    private String loginAna() {
        return accessToken("intern", "ana@escola-a.pt", "palavra-passe-da-ana");
    }

    // HTML com o tamanho exato pedido, para o limite contar as tags
    private static String html(int length) {
        String open = "<p>";
        String close = "</p>";
        return open + "a".repeat(length - open.length() - close.length()) + close;
    }

    private Instant timestamp(String column) {
        return jdbcTemplate.queryForObject("SELECT " + column + " FROM weekly_activity", OffsetDateTime.class).toInstant();
    }

    private HttpStatusCode getStatus(String uri, long internshipId) {
        return api().get()
                .uri(uri, internshipId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
                .retrieve()
                .toBodilessEntity()
                .getStatusCode();
    }

    private int weekRows() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM weekly_activity", Integer.class);
    }

    private ResponseEntity<Week> putWeek(long internshipId, String weekStart, String description, String reflection) {
        return putWeek(internshipId, weekStart, description, reflection, Week.class);
    }

    private <T> ResponseEntity<T> putWeek(long internshipId, String weekStart, String description, String reflection,
                                          Class<T> type) {
        return api().put()
                .uri("/api/internships/{i}/weekly-activities/{w}", internshipId, weekStart)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("descriptionHtml", description, "reflectionHtml", reflection))
                .retrieve()
                .toEntity(type);
    }

    private HttpStatusCode putWeekStatus(String weekStart) {
        return putWeek(anaInternship, weekStart, "<p>Texto</p>", "", String.class).getStatusCode();
    }

    private ResponseEntity<Week[]> getWeeks(long internshipId) {
        return api().get()
                .uri("/api/internships/{i}/weekly-activities", internshipId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
                .retrieve()
                .toEntity(Week[].class);
    }

    private ResponseEntity<FinalSection> putFinalSection(long internshipId, String companyDescription,
                                                         String selfAssessment) {
        return putFinalSection(internshipId, companyDescription, selfAssessment, FinalSection.class);
    }

    private <T> ResponseEntity<T> putFinalSection(long internshipId, String companyDescription, String selfAssessment,
                                                  Class<T> type) {
        return api().put()
                .uri("/api/internships/{i}/final-section", internshipId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("companyDescriptionHtml", companyDescription, "selfAssessmentHtml", selfAssessment))
                .retrieve()
                .toEntity(type);
    }

    private ResponseEntity<FinalSection> getFinalSection(long internshipId) {
        return api().get()
                .uri("/api/internships/{i}/final-section", internshipId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
                .retrieve()
                .toEntity(FinalSection.class);
    }
}
