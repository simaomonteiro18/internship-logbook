package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;

import com.simaomonteiro.internshiplogbook.auth.IssuedTutorLink;
import com.simaomonteiro.internshiplogbook.auth.TutorLinkService;
import com.simaomonteiro.internshiplogbook.company.CompanyTutorRepository;
import com.simaomonteiro.internshiplogbook.hours.HourEntry;
import com.simaomonteiro.internshiplogbook.hours.HourRegistryService;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

class TutorApiIT extends IntegrationTest {

    // o relogio dos testes comeca na segunda-feira 14/09/2026
    static final LocalDate MONDAY = LocalDate.of(2026, 9, 14);

    record Internship(Long id, String internName, String startDate, String endDate, int requiredHours) {
    }

    record Registry(Long id, String workDate, long workedMinutes, String status, String rejectionReason,
                    String reversalReason) {
    }

    record Summary(long approvedMinutes, int requiredHours) {
    }

    @Autowired
    HourRegistryService service;

    @Autowired
    TutorLinkService tutorLinkService;

    @Autowired
    CompanyTutorRepository tutors;

    long schoolA;
    long schoolB;
    long anaId;
    long ruiId;
    long brunoId;
    long rita;
    long anaInternship;
    long ruiInternship;
    long brunoInternship;
    long ritaLinkId;
    String ritaJwt;

    @BeforeEach
    void data() {
        schoolA = insertSchool("Escola A");
        anaId = insertIntern(schoolA, "Ana Silva", "ana@escola-a.pt", "palavra-passe-da-ana");
        ruiId = insertIntern(schoolA, "Rui Lopes", "rui@escola-a.pt", "palavra-passe-do-rui");
        long carla = insertSupervisor(schoolA, "Carla Sousa", "carla@escola-a.pt", "palavra-passe-da-carla");
        long companyA = insertCompany(schoolA, "Oficina Lda");
        rita = insertTutor(schoolA, companyA, "Rita Gomes", "rita@oficina.pt");
        long paulo = insertTutor(schoolA, companyA, "Paulo Dias", "paulo@oficina.pt");
        anaInternship = insertInternship(schoolA, anaId, carla, rita, companyA,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 300);
        ruiInternship = insertInternship(schoolA, ruiId, carla, paulo, companyA,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 300);

        schoolB = insertSchool("Escola B");
        brunoId = insertIntern(schoolB, "Bruno Costa", "bruno@escola-b.pt", "palavra-passe-do-bruno");
        long diogo = insertSupervisor(schoolB, "Diogo Reis", "diogo@escola-b.pt", "palavra-passe-do-diogo");
        long companyB = insertCompany(schoolB, "Loja SA");
        long marta = insertTutor(schoolB, companyB, "Marta Pinto", "marta@loja.pt");
        brunoInternship = insertInternship(schoolB, brunoId, diogo, marta, companyB,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 400);

        IssuedTutorLink link = issue(schoolA, rita);
        ritaLinkId = link.linkId();
        ritaJwt = tutorSession(link.token());
    }

    @Test
    void tutorListsOnlyOwnInternships() {
        Internship[] internships = request(HttpMethod.GET, "/api/tutor/internships", ritaJwt).toEntity(Internship[].class).getBody();

        assertThat(internships).containsExactly(new Internship(anaInternship, "Ana Silva", "2026-09-01", "2026-12-18", 300));
    }

    @Test
    void tutorListsRegistriesWithoutDraftsAndFiltersByStatus() {
        long draft = createRegistry(schoolA, anaId, anaInternship, MONDAY);
        long submitted = submittedRegistry(schoolA, anaId, anaInternship, MONDAY.minusDays(1));
        long approved = submittedRegistry(schoolA, anaId, anaInternship, MONDAY.minusDays(2));
        asTenant(schoolA, () -> service.approve(rita, ritaLinkId, approved));

        assertThat(listIds(anaInternship, null)).containsExactly(approved, submitted).doesNotContain(draft);
        assertThat(listIds(anaInternship, "SUBMITTED")).containsExactly(submitted);
        assertThat(listIds(anaInternship, "APPROVED")).containsExactly(approved);
        assertThat(listIds(anaInternship, "DRAFT")).isEmpty();
    }

    @Test
    void tutorApprovesRejectsAndReversesRecordingTutorAndLink() {
        long first = submittedRegistry(schoolA, anaId, anaInternship, MONDAY.minusDays(1));
        long second = submittedRegistry(schoolA, anaId, anaInternship, MONDAY);
        String ana = accessToken("intern", "ana@escola-a.pt", "palavra-passe-da-ana");
        assertThat(summary(ana).approvedMinutes()).isZero();

        ResponseEntity<Registry> approved = request(HttpMethod.POST, "/api/tutor/hour-registries/" + first + "/approve", ritaJwt)
                .toEntity(Registry.class);
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().status()).isEqualTo("APPROVED");
        assertThat(summary(ana).approvedMinutes()).isEqualTo(480);

        ResponseEntity<Registry> rejected = withReason("/api/tutor/hour-registries/" + second + "/reject", "Saída às 16:00.")
                .toEntity(Registry.class);
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rejected.getBody().rejectionReason()).isEqualTo("Saída às 16:00.");
        assertThat(row(second)).containsEntry("status", "REJECTED")
                .containsEntry("validated_by", rita)
                .containsEntry("validated_via_link_id", ritaLinkId);

        // a reversao e com outra sessao, de outro link: o validated_via_link_id continua a ser o de quem aprovou
        IssuedTutorLink newLink = issue(schoolA, rita);
        String newJwt = tutorSession(newLink.token());
        ResponseEntity<Registry> reversed = requestWithBody(HttpMethod.POST, "/api/tutor/hour-registries/" + first + "/reverse", newJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("reason", "As horas eram de terça-feira."))
                .retrieve()
                .toEntity(Registry.class);
        assertThat(reversed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(row(first)).containsEntry("status", "REVERSED")
                .containsEntry("validated_by", rita)
                .containsEntry("validated_via_link_id", ritaLinkId)
                .containsEntry("reversed_by", rita)
                .containsEntry("reversal_reason", "As horas eram de terça-feira.");
        assertThat(summary(ana).approvedMinutes()).isZero();

        // a rejeicao e a reversao deixam o aviso ao estagiario no outbox; a aprovacao nao avisa ninguem
        assertThat(jdbcTemplate.queryForList(
                "SELECT type || ' ' || (payload ->> 'registryId') FROM outbox_message ORDER BY created_at, type", String.class))
                .containsExactly("REGISTRY_REJECTED " + second, "REGISTRY_REVERSED " + first);
    }

    @Test
    void transitionNotAllowedByStatusGives409AndMissingReasonGives400() {
        long submitted = submittedRegistry(schoolA, anaId, anaInternship, MONDAY);
        long draft = createRegistry(schoolA, anaId, anaInternship, MONDAY.minusDays(1));

        assertThat(status(HttpMethod.POST, "/api/tutor/hour-registries/" + submitted + "/reverse", Map.of("reason", "x")))
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(status(HttpMethod.POST, "/api/tutor/hour-registries/" + draft + "/approve", null))
                .isEqualTo(HttpStatus.CONFLICT);
        ResponseEntity<ProblemDetail> noReason = withReason("/api/tutor/hour-registries/" + submitted + "/reject", " ")
                .toEntity(ProblemDetail.class);
        assertThat(noReason.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(noReason.getBody().getDetail()).isEqualTo("O motivo é obrigatório.");

        assertThat(status(HttpMethod.POST, "/api/tutor/hour-registries/" + submitted + "/approve", null))
                .isEqualTo(HttpStatus.OK);
        ResponseEntity<ProblemDetail> twice = request(HttpMethod.POST, "/api/tutor/hour-registries/" + submitted + "/approve", ritaJwt)
                .toEntity(ProblemDetail.class);
        assertThat(twice.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(twice.getBody().getDetail()).isEqualTo("Não é possível aprovar um registo no estado APPROVED.");
    }

    @Test
    void tutorDoesNotReachInternshipsOrRegistriesOfAnotherTutorOfSameSchool() {
        long ruiRegistry = submittedRegistry(schoolA, ruiId, ruiInternship, MONDAY);

        assertNoAccess(ruiInternship, ruiRegistry);
        assertThat(rowStatus(ruiRegistry)).isEqualTo("SUBMITTED");
    }

    @Test
    void tutorDoesNotReachInternshipsOrRegistriesOfAnotherSchool() {
        long brunoRegistry = submittedRegistry(schoolB, brunoId, brunoInternship, MONDAY);

        assertNoAccess(brunoInternship, brunoRegistry);
        assertThat(rowStatus(brunoRegistry)).isEqualTo("SUBMITTED");
    }

    @Test
    void internAndSupervisorJwtOnTutorEndpointsGive403() {
        long registry = submittedRegistry(schoolA, anaId, anaInternship, MONDAY);
        String ana = accessToken("intern", "ana@escola-a.pt", "palavra-passe-da-ana");
        String carla = accessToken("supervisor", "carla@escola-a.pt", "palavra-passe-da-carla");

        for (String jwt : new String[] {ana, carla}) {
            assertThat(request(HttpMethod.GET, "/api/tutor/internships", jwt).toBodilessEntity().getStatusCode())
                    .isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(request(HttpMethod.POST, "/api/tutor/hour-registries/" + registry + "/approve", jwt)
                    .toBodilessEntity().getStatusCode())
                    .isEqualTo(HttpStatus.FORBIDDEN);
        }
        assertThat(rowStatus(registry)).isEqualTo("SUBMITTED");
    }

    @Test
    void tutorJwtOnInternAndSupervisorEndpointsGives403() {
        String uri = "/api/internships/" + anaInternship;

        assertThat(request(HttpMethod.GET, uri + "/hour-registries", ritaJwt).toBodilessEntity().getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(request(HttpMethod.GET, uri + "/hours-summary", ritaJwt).toBodilessEntity().getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(requestWithBody(HttpMethod.POST, uri + "/hour-registries", ritaJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("workDate", "2026-09-14", "startTime", "09:00", "endTime", "17:00", "breakMinutes", 0))
                .retrieve().toBodilessEntity().getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(request(HttpMethod.GET, "/api/interns", ritaJwt).toBodilessEntity().getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void tutorEndpointsWithoutTokenGive401() {
        HttpStatusCode status = api().get().uri("/api/tutor/internships").retrieve().toBodilessEntity().getStatusCode();

        assertThat(status).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private void assertNoAccess(long internshipId, long registryId) {
        assertThat(status(HttpMethod.GET, "/api/tutor/internships/" + internshipId + "/hour-registries", null))
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(status(HttpMethod.POST, "/api/tutor/hour-registries/" + registryId + "/approve", null))
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(status(HttpMethod.POST, "/api/tutor/hour-registries/" + registryId + "/reject", Map.of("reason", "Não.")))
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(status(HttpMethod.POST, "/api/tutor/hour-registries/" + registryId + "/reverse", Map.of("reason", "Não.")))
                .isEqualTo(HttpStatus.NOT_FOUND);
        Internship[] own = request(HttpMethod.GET, "/api/tutor/internships", ritaJwt).toEntity(Internship[].class).getBody();
        assertThat(own).extracting(Internship::id).doesNotContain(internshipId);
    }

    private IssuedTutorLink issue(long tenantId, long tutorId) {
        return tutorLinkService.issue(asTenant(tenantId, () -> tutors.findById(tutorId).orElseThrow()));
    }

    private String tutorSession(String token) {
        ResponseEntity<LoginResponse> response = api().post()
                .uri("/api/auth/tutor/session")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("token", token))
                .retrieve()
                .toEntity(LoginResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody().accessToken();
    }

    private long createRegistry(long tenantId, long internId, long internshipId, LocalDate date) {
        return asTenant(tenantId, () -> service.create(internId, internshipId,
                new HourEntry(date, LocalTime.of(9, 0), LocalTime.of(17, 0), 0))).getId();
    }

    private long submittedRegistry(long tenantId, long internId, long internshipId, LocalDate date) {
        long id = createRegistry(tenantId, internId, internshipId, date);
        asTenant(tenantId, () -> service.submit(internId, internshipId, id));
        return id;
    }

    private RestClient.ResponseSpec request(HttpMethod method, String uri, String jwt) {
        return api().method(method)
                .uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                .retrieve();
    }

    private RestClient.RequestBodySpec requestWithBody(HttpMethod method, String uri, String jwt) {
        return api().method(method)
                .uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt);
    }

    private RestClient.ResponseSpec withReason(String uri, String reason) {
        return requestWithBody(HttpMethod.POST, uri, ritaJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("reason", reason))
                .retrieve();
    }

    private HttpStatusCode status(HttpMethod method, String uri, Map<String, String> body) {
        RestClient.RequestBodySpec spec = requestWithBody(method, uri, ritaJwt);
        if (body != null) {
            spec.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        return spec.retrieve().toBodilessEntity().getStatusCode();
    }

    private Long[] listIds(long internshipId, String status) {
        String uri = "/api/tutor/internships/" + internshipId + "/hour-registries" + (status == null ? "" : "?status=" + status);
        Registry[] registries = request(HttpMethod.GET, uri, ritaJwt).toEntity(Registry[].class).getBody();
        return Arrays.stream(registries).map(Registry::id).toArray(Long[]::new);
    }

    private Summary summary(String internJwt) {
        return request(HttpMethod.GET, "/api/internships/" + anaInternship + "/hours-summary", internJwt).body(Summary.class);
    }

    private Map<String, Object> row(long id) {
        return jdbcTemplate.queryForMap("SELECT * FROM hour_registry WHERE id = ?", id);
    }

    private String rowStatus(long id) {
        return jdbcTemplate.queryForObject("SELECT status FROM hour_registry WHERE id = ?", String.class, id);
    }
}
