package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;

import com.simaomonteiro.internshiplogbook.auth.IssuedTutorLink;
import com.simaomonteiro.internshiplogbook.auth.TutorLinkService;
import com.simaomonteiro.internshiplogbook.company.CompanyTutorRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Object;

// um estagio que acaba na sexta-feira 18/09/2026, com o caderno da Ana completo, visto as 10:00 desse dia em Lisboa
abstract class NotebookDeliveryTestBase extends IntegrationTest {

    static final LocalDate START_DATE = LocalDate.of(2026, 9, 1);
    static final LocalDate END_DATE = LocalDate.of(2026, 9, 18);
    static final Instant LAST_DAY = Instant.parse("2026-09-18T09:00:00Z");
    static final String LOCKED = "O caderno foi entregue. Pede ao professor acompanhante para o reabrir.";

    static final ParameterizedTypeReference<Map<String, Object>> OBJECT = new ParameterizedTypeReference<>() {
    };
    static final ParameterizedTypeReference<List<Map<String, Object>>> LIST = new ParameterizedTypeReference<>() {
    };

    static S3Client s3;

    @Autowired
    TutorLinkService tutorLinkService;

    @Autowired
    CompanyTutorRepository tutors;

    long schoolA;
    long tutorA;
    long carlaId;
    long internship;
    String ana;
    String carla;

    @BeforeAll
    static void openS3() {
        s3 = s3Client();
    }

    @AfterAll
    static void closeS3() {
        s3.close();
    }

    // os ids recomecam em cada teste, por isso as chaves de um teste apareciam no seguinte
    @BeforeEach
    void cleanBucket() {
        keys().forEach(key -> s3.deleteObject(request -> request.bucket(BUCKET).key(key)));
    }

    @BeforeEach
    void completeNotebook() {
        CLOCK.set(LAST_DAY);
        schoolA = insertSchool("Escola A");
        long anaId = insertIntern(schoolA, "Ana Conceição", "ana@escola-a.pt", "palavra-passe-da-ana");
        carlaId = insertSupervisor(schoolA, "Carla Sousa", "carla@escola-a.pt", "palavra-passe-da-carla");
        long company = insertCompany(schoolA, "Oficina Lda");
        tutorA = insertTutor(schoolA, company, "Rita Gomes", "rita@oficina.pt");
        internship = insertInternship(schoolA, anaId, carlaId, tutorA, company, START_DATE, END_DATE, 100);
        insertRegistry("2026-09-02", "APPROVED");
        for (String week : List.of("2026-08-31", "2026-09-07", "2026-09-14")) {
            insertWeek(week, "<p>Trabalho da semana</p>");
        }
        jdbcTemplate.update("""
                INSERT INTO notebook_final_section
                    (tenant_id, internship_id, company_description_html, self_assessment_html, created_at, updated_at)
                VALUES (?, ?, '<p>Oficina de reparação</p>', '<p>Cumpri</p>', now(), now())
                """, schoolA, internship);
        ana = loginAna();
        carla = accessToken("supervisor", "carla@escola-a.pt", "palavra-passe-da-carla");
    }

    String loginAna() {
        return accessToken("intern", "ana@escola-a.pt", "palavra-passe-da-ana");
    }

    long insertRegistry(String workDate, String status) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO hour_registry (tenant_id, internship_id, work_date, start_time, end_time, break_minutes,
                                           status, created_at, updated_at)
                VALUES (?, ?, ?::date, '09:00', '17:30', 60, ?, now(), now()) RETURNING id
                """, Long.class, schoolA, internship, workDate, status);
    }

    void insertWeek(String weekStart, String description) {
        jdbcTemplate.update("""
                INSERT INTO weekly_activity
                    (tenant_id, internship_id, week_start, description_html, reflection_html, created_at, updated_at)
                VALUES (?, ?, ?::date, ?, '', now(), now())
                """, schoolA, internship, weekStart, description);
    }

    String tutorToken() {
        IssuedTutorLink link = tutorLinkService.issue(asTenant(schoolA, () -> tutors.findById(tutorA).orElseThrow()));
        return api().post()
                .uri("/api/auth/tutor/session")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("token", link.token()))
                .retrieve()
                .body(LoginResponse.class)
                .accessToken();
    }

    // pedidos

    RestClient.ResponseSpec call(HttpMethod method, String token, String path, Object body) {
        RestClient.RequestBodySpec request = api().method(method)
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        return request.retrieve();
    }

    ResponseEntity<Map<String, Object>> deliver() {
        return deliver(internship, ana);
    }

    ResponseEntity<Map<String, Object>> deliver(long internshipId, String token) {
        return call(HttpMethod.POST, token, internPath(internshipId), null).toEntity(OBJECT);
    }

    void delivered() {
        assertThat(deliver().getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    ResponseEntity<Map<String, Object>> reopen(long internshipId, String token, Object body) {
        return call(HttpMethod.POST, token, "/api/supervisor/internships/" + internshipId + "/notebook/reopen", body)
                .toEntity(OBJECT);
    }

    static String internPath(long internshipId) {
        return "/api/internships/" + internshipId + "/notebook/deliveries";
    }

    static String supervisorPath(long internshipId) {
        return "/api/supervisor/internships/" + internshipId + "/notebook/deliveries";
    }

    // o que ficou gravado

    List<Map<String, Object>> deliveryRows() {
        return jdbcTemplate.queryForList("SELECT * FROM notebook_delivery ORDER BY internship_id, version");
    }

    int outboxCount() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM outbox_message", Integer.class);
    }

    static List<String> keys() {
        return s3.listObjectsV2(request -> request.bucket(BUCKET)).contents().stream().map(S3Object::key).toList();
    }

    static void putTemplate(String key, byte[] content) {
        s3.putObject(request -> request.bucket(BUCKET).key(key), RequestBody.fromBytes(content));
    }

    void useTemplate(long schoolId, String key) {
        jdbcTemplate.update("UPDATE school SET pdf_template_key = ? WHERE id = ?", key, schoolId);
    }

    static String jarTemplateSha256() {
        try {
            return sha256Hex(new ClassPathResource("notebook/default-template.html").getContentAsByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static byte[] file(String key) {
        return s3.getObjectAsBytes(request -> request.bucket(BUCKET).key(key)).asByteArray();
    }

    static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
