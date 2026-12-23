package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;

import com.simaomonteiro.internshiplogbook.hours.HourEntry;
import com.simaomonteiro.internshiplogbook.hours.HourRegistry;
import com.simaomonteiro.internshiplogbook.hours.HourRegistryRepository;
import com.simaomonteiro.internshiplogbook.hours.HourRegistryService;
import com.simaomonteiro.internshiplogbook.hours.HourRegistryStatus;
import com.simaomonteiro.internshiplogbook.internship.InternshipRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

class HourRegistryApiIT extends IntegrationTest {

    // o relogio dos testes comeca na segunda-feira 14/09/2026, as 10:00 em Lisboa
    static final String TODAY = "2026-09-14";
    static final String SATURDAY = "2026-09-12";

    record Registry(Long id, String workDate, String startTime, String endTime, int breakMinutes, long workedMinutes,
                    String status, String rejectionReason, String reversalReason) {
    }

    record Summary(long approvedMinutes, int requiredHours) {
    }

    @Autowired
    HourRegistryService service;

    @Autowired
    HourRegistryRepository registries;

    @Autowired
    InternshipRepository internships;

    long schoolA;
    long schoolB;
    long ruiId;
    long brunoId;
    long tutorB;
    long tutorA;
    long linkA;
    long linkB;
    long anaInternship;
    long ruiInternship;
    long internshipInB;
    String ana;

    @BeforeEach
    void data() {
        schoolA = insertSchool("Escola A");
        schoolB = insertSchool("Escola B");

        long anaId = insertIntern(schoolA, "Ana Silva", "ana@escola-a.pt", "palavra-passe-da-ana");
        ruiId = insertIntern(schoolA, "Rui Lopes", "rui@escola-a.pt", "palavra-passe-do-rui");
        long carla = insertSupervisor(schoolA, "Carla Sousa", "carla@escola-a.pt", "palavra-passe-da-carla");
        long companyA = insertCompany(schoolA, "Oficina Lda");
        tutorA = insertTutor(schoolA, companyA, "Rita Gomes", "rita@oficina.pt");
        linkA = insertTutorLink(schoolA, tutorA);
        anaInternship = insertInternship(schoolA, anaId, carla, tutorA, companyA,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 300);
        ruiInternship = insertInternship(schoolA, ruiId, carla, tutorA, companyA,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 300);

        brunoId = insertIntern(schoolB, "Bruno Costa", "bruno@escola-b.pt", "palavra-passe-do-bruno");
        long diogo = insertSupervisor(schoolB, "Diogo Reis", "diogo@escola-b.pt", "palavra-passe-do-diogo");
        long companyB = insertCompany(schoolB, "Loja SA");
        tutorB = insertTutor(schoolB, companyB, "Marta Pinto", "marta@loja.pt");
        linkB = insertTutorLink(schoolB, tutorB);
        internshipInB = insertInternship(schoolB, brunoId, diogo, tutorB, companyB,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 400);

        ana = accessToken("intern", "ana@escola-a.pt", "palavra-passe-da-ana");
    }

    @Test
    void createsDraftAndListsIt() {
        ResponseEntity<Registry> created = create(anaInternship, body(TODAY, "09:00", "17:30", 30), Registry.class);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody().status()).isEqualTo("DRAFT");
        assertThat(created.getBody().startTime()).isEqualTo("09:00");
        assertThat(created.getBody().workedMinutes()).isEqualTo(480);

        Registry[] listed = get("/api/internships/{i}/hour-registries", anaInternship).toEntity(Registry[].class).getBody();
        assertThat(listed).extracting(Registry::id).containsExactly(created.getBody().id());
    }

    @Test
    void incoherentEntriesGive400() {
        assertThat(createStatus(body(TODAY, "17:00", "09:00", 0))).as("saida antes da entrada").isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(createStatus(body(TODAY, "09:00", "10:00", 90))).as("pausa maior do que a duracao").isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(createStatus(body("2026-08-31", "09:00", "17:00", 0))).as("antes do estagio").isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(createStatus(body("2026-12-19", "09:00", "17:00", 0))).as("depois do estagio").isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(createStatus(body("2026-09-15", "09:00", "17:00", 0))).as("amanha").isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(createStatus(body(TODAY, "09:00", "17:00", -5))).as("pausa negativa").isEqualTo(HttpStatus.BAD_REQUEST);

        Map<String, Object> missingEnd = body(TODAY, "09:00", "17:00", 0);
        missingEnd.remove("endTime");
        assertThat(createStatus(missingEnd)).as("sem hora de saida").isEqualTo(HttpStatus.BAD_REQUEST);

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM hour_registry", Integer.class)).isZero();
    }

    @Test
    void incoherentEntryExplainsWhy() {
        ResponseEntity<ProblemDetail> response = create(anaInternship, body("2026-09-15", "09:00", "17:00", 0), ProblemDetail.class);

        assertThat(response.getBody().getDetail()).isEqualTo("A data não pode ser no futuro.");
    }

    @Test
    void saturdayAndFourteenHourDayAreAccepted() {
        ResponseEntity<Registry> saturday = create(anaInternship, body(SATURDAY, "10:00", "14:00", 0), Registry.class);
        ResponseEntity<Registry> longDay = create(anaInternship, body(TODAY, "07:00", "21:00", 0), Registry.class);

        assertThat(saturday.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(longDay.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(longDay.getBody().workedMinutes()).isEqualTo(14 * 60);
    }

    // "hoje" e o dia em Lisboa: as 23:30 UTC de 14/09 ja e dia 15 em Lisboa (horario de verao)
    @Test
    void todayIsTheDayInLisbon() {
        CLOCK.set(Instant.parse("2026-09-14T23:30:00Z"));
        // o token do @BeforeEach foi emitido as 09:00 e ja expirou a esta hora
        ana = accessToken("intern", "ana@escola-a.pt", "palavra-passe-da-ana");

        assertThat(createStatus(body("2026-09-15", "00:00", "00:30", 0))).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void editWorksInDraftAndRejectedAndGives409InSubmittedAndApproved() {
        long id = createId(TODAY);

        ResponseEntity<Registry> edited = edit(id, body(TODAY, "08:00", "12:00", 0), Registry.class);
        assertThat(edited.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(edited.getBody().workedMinutes()).isEqualTo(240);

        submit(id);
        assertThat(edit(id, body(TODAY, "08:00", "13:00", 0), String.class).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        asTenant(schoolA, () -> service.reject(tutorA, linkA, id, "Saída às 13:00."));
        ResponseEntity<Registry> corrected = edit(id, body(TODAY, "08:00", "13:00", 0), Registry.class);
        assertThat(corrected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(corrected.getBody().rejectionReason()).isEqualTo("Saída às 13:00.");

        Registry resubmitted = submit(id);
        assertThat(resubmitted.status()).isEqualTo("SUBMITTED");
        assertThat(resubmitted.rejectionReason()).isNull();

        asTenant(schoolA, () -> service.approve(tutorA, linkA, id));
        ResponseEntity<ProblemDetail> editApproved = edit(id, body(TODAY, "08:00", "18:00", 0), ProblemDetail.class);
        assertThat(editApproved.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(editApproved.getBody().getDetail()).isEqualTo("Não é possível editar um registo no estado APPROVED.");
        assertThat(workedMinutes(id)).isEqualTo(300);
    }

    @Test
    void submittingTwiceGives409() {
        long id = createId(TODAY);
        submit(id);

        assertThat(submitStatus(id)).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void deletingDraftGives204AndRemovesIt() {
        long id = createId(TODAY);

        assertThat(delete(id)).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM hour_registry WHERE id = ?", Integer.class, id)).isZero();
        assertThat(delete(id)).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void deletingInAnyOtherStatusGives409() {
        long submitted = createId("2026-09-07");
        submit(submitted);

        long approved = createId("2026-09-08");
        submit(approved);
        asTenant(schoolA, () -> service.approve(tutorA, linkA, approved));

        long rejected = createId("2026-09-09");
        submit(rejected);
        asTenant(schoolA, () -> service.reject(tutorA, linkA, rejected, "Não esteve cá."));

        long reversed = createId("2026-09-10");
        submit(reversed);
        asTenant(schoolA, () -> service.approve(tutorA, linkA, reversed));
        asTenant(schoolA, () -> service.reverse(tutorA, reversed, "Dia errado."));

        for (long id : new long[] {submitted, approved, rejected, reversed}) {
            assertThat(delete(id)).as("registo %d", id).isEqualTo(HttpStatus.CONFLICT);
        }
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM hour_registry", Integer.class)).isEqualTo(4);
    }

    @Test
    void secondValidEntryForSameDayIsRefusedButReversedDayCanBeRegisteredAgain() {
        long first = createId(TODAY);

        ResponseEntity<ProblemDetail> duplicate = create(anaInternship, body(TODAY, "14:00", "18:00", 0), ProblemDetail.class);
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().getDetail()).isEqualTo("Já existe um registo de horas para este dia.");

        submit(first);
        asTenant(schoolA, () -> service.approve(tutorA, linkA, first));
        asTenant(schoolA, () -> service.reverse(tutorA, first, "Faltou meia hora."));

        long replacement = createId(TODAY);
        assertThat(replacement).isNotEqualTo(first);
        assertThat(createStatus(body(TODAY, "14:00", "18:00", 0))).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void editingOntoADayThatAlreadyHasAnEntryGives409() {
        createId(TODAY);
        long other = createId(SATURDAY);

        assertThat(edit(other, body(TODAY, "09:00", "17:00", 0), String.class).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void summaryReturnsApprovedMinutesAndRequiredHours() {
        long id = createId(TODAY);
        submit(id);
        asTenant(schoolA, () -> service.approve(tutorA, linkA, id));
        createId(SATURDAY);

        Summary summary = get("/api/internships/{i}/hours-summary", anaInternship).body(Summary.class);

        assertThat(summary).isEqualTo(new Summary(450, 300));
    }

    @Test
    void anotherInternsInternshipOrRegistryGives404() {
        long ruiRegistry = asTenant(schoolA, () -> service.create(ruiId, ruiInternship,
                new HourEntry(LocalDate.parse(TODAY), LocalTime.of(9, 0), LocalTime.of(17, 0), 0))).getId();

        assertThat(get("/api/internships/{i}/hour-registries", ruiInternship).toBodilessEntity().getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get("/api/internships/{i}/hours-summary", ruiInternship).toBodilessEntity().getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(create(ruiInternship, body(SATURDAY, "09:00", "17:00", 0), String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);

        // o registo do Rui pedido pelo caminho do estagio da Ana
        assertThat(edit(ruiRegistry, body(TODAY, "09:00", "12:00", 0), String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(submitStatus(ruiRegistry)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(delete(ruiRegistry)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM hour_registry WHERE id = ?", String.class, ruiRegistry))
                .isEqualTo("DRAFT");
    }

    @Test
    void supervisorTokenGives403() {
        String carla = accessToken("supervisor", "carla@escola-a.pt", "palavra-passe-da-carla");

        HttpStatusCode status = api().get()
                .uri("/api/internships/{i}/hour-registries", anaInternship)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + carla)
                .retrieve()
                .toBodilessEntity()
                .getStatusCode();

        assertThat(status).isEqualTo(HttpStatus.FORBIDDEN);
    }

    // teste de fuga com dados validos de cada escola: pela API a Ana nao chega ao estagio nem aos registos do Bruno,
    // e pelos repositorios, com a escola A na sessao, as linhas da escola B nem existem
    @Test
    void internOfSchoolADoesNotReachDataOfSchoolB() {
        long brunoRegistry = asTenant(schoolB, () -> service.create(brunoId, internshipInB,
                new HourEntry(LocalDate.parse(TODAY), LocalTime.of(9, 0), LocalTime.of(17, 0), 0))).getId();
        asTenant(schoolB, () -> service.submit(brunoId, internshipInB, brunoRegistry));
        asTenant(schoolB, () -> service.approve(tutorB, linkB, brunoRegistry));

        assertThat(get("/api/internships/{i}/hour-registries", internshipInB).toBodilessEntity().getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get("/api/internships/{i}/hours-summary", internshipInB).toBodilessEntity().getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(create(internshipInB, body(SATURDAY, "09:00", "17:00", 0), String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(edit(brunoRegistry, body(TODAY, "09:00", "12:00", 0), String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(delete(brunoRegistry)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get("/api/internships/{i}/hour-registries", anaInternship).toEntity(Registry[].class).getBody()).isEmpty();
        assertThat(get("/api/internships/{i}/hours-summary", anaInternship).body(Summary.class).approvedMinutes()).isZero();

        assertThat(asTenant(schoolA, () -> internships.findById(internshipInB))).isEmpty();
        assertThat(asTenant(schoolA, () -> registries.findById(brunoRegistry))).isEmpty();
        assertThat(asTenant(schoolA, () -> registries.findByInternshipIdAndStatus(internshipInB, HourRegistryStatus.APPROVED)))
                .isEmpty();
        assertThat(asTenant(schoolB, () -> registries.findByInternshipIdAndStatus(internshipInB, HourRegistryStatus.APPROVED)))
                .extracting(HourRegistry::getId).containsExactly(brunoRegistry);
    }

    private static Map<String, Object> body(String date, String start, String end, int breakMinutes) {
        Map<String, Object> body = new HashMap<>();
        body.put("workDate", date);
        body.put("startTime", start);
        body.put("endTime", end);
        body.put("breakMinutes", breakMinutes);
        return body;
    }

    private <T> ResponseEntity<T> create(long internshipId, Map<String, Object> body, Class<T> type) {
        return api().post()
                .uri("/api/internships/{i}/hour-registries", internshipId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toEntity(type);
    }

    private HttpStatusCode createStatus(Map<String, Object> body) {
        return create(anaInternship, body, String.class).getStatusCode();
    }

    private long createId(String date) {
        ResponseEntity<Registry> response = create(anaInternship, body(date, "09:00", "17:00", 30), Registry.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody().id();
    }

    private <T> ResponseEntity<T> edit(long id, Map<String, Object> body, Class<T> type) {
        return api().put()
                .uri("/api/internships/{i}/hour-registries/{id}", anaInternship, id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toEntity(type);
    }

    private RestClient.ResponseSpec submitRequest(long id) {
        return api().post()
                .uri("/api/internships/{i}/hour-registries/{id}/submit", anaInternship, id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
                .retrieve();
    }

    private Registry submit(long id) {
        ResponseEntity<Registry> response = submitRequest(id).toEntity(Registry.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private HttpStatusCode submitStatus(long id) {
        return submitRequest(id).toBodilessEntity().getStatusCode();
    }

    private HttpStatusCode delete(long id) {
        return api().delete()
                .uri("/api/internships/{i}/hour-registries/{id}", anaInternship, id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
                .retrieve()
                .toBodilessEntity()
                .getStatusCode();
    }

    private RestClient.ResponseSpec get(String uri, long internshipId) {
        return api().get()
                .uri(uri, internshipId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
                .retrieve();
    }

    private long workedMinutes(long id) {
        return jdbcTemplate.queryForObject(
                "SELECT EXTRACT(EPOCH FROM (end_time - start_time))::int / 60 - break_minutes FROM hour_registry WHERE id = ?",
                Long.class, id);
    }
}
