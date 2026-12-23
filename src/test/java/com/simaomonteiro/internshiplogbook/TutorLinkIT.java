package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;

import com.simaomonteiro.internshiplogbook.auth.IssuedTutorLink;
import com.simaomonteiro.internshiplogbook.auth.TutorLinkService;
import com.simaomonteiro.internshiplogbook.company.CompanyTutor;
import com.simaomonteiro.internshiplogbook.company.CompanyTutorRepository;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.client.RestClient;

@ExtendWith(OutputCaptureExtension.class)
class TutorLinkIT extends IntegrationTest {

    static final String INVALID_LINK = "Link inválido ou expirado. Peça um link novo.";
    static final String NEW_LINK_BODY = "{\"message\":\"Se o link for válido, vai receber um link novo no email registado.\"}";

    @Autowired
    TutorLinkService tutorLinkService;

    @Autowired
    CompanyTutorRepository tutors;

    @Autowired
    LoggingSystem loggingSystem;

    long schoolA;
    long schoolB;
    long rita;
    long paulo;
    long marta;

    @BeforeEach
    void data() {
        schoolA = insertSchool("Escola A");
        long companyA = insertCompany(schoolA, "Oficina Lda");
        rita = insertTutor(schoolA, companyA, "Rita Gomes", "rita@oficina.pt");
        paulo = insertTutor(schoolA, companyA, "Paulo Dias", "paulo@oficina.pt");

        schoolB = insertSchool("Escola B");
        long companyB = insertCompany(schoolB, "Loja SA");
        marta = insertTutor(schoolB, companyB, "Marta Pinto", "marta@loja.pt");

        // o tutor so precisa de estagios para o pedido a /api/tutor/internships ter algo a devolver
        long intern = insertIntern(schoolB, "Bruno Costa", "bruno@escola-b.pt", "palavra-passe-do-bruno");
        long supervisor = insertSupervisor(schoolB, "Diogo Reis", "diogo@escola-b.pt", "palavra-passe-do-diogo");
        insertInternship(schoolB, intern, supervisor, marta, companyB, LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 400);
    }

    @Test
    void validLinkGivesTutorJwtWithTenantAndLinkId() {
        IssuedTutorLink link = issue(schoolB, marta);

        ResponseEntity<LoginResponse> response = session(link.token()).toEntity(LoginResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().expiresIn()).isEqualTo(Duration.ofMinutes(30).toSeconds());
        Jwt jwt = decode(response.getBody().accessToken());
        assertThat(jwt.getSubject()).isEqualTo(String.valueOf(marta));
        assertThat(jwt.getClaimAsString("role")).isEqualTo("TUTOR");
        assertThat(jwt.<Number>getClaim("tenant_id").longValue()).isEqualTo(schoolB);
        assertThat(jwt.<Number>getClaim("link_id").longValue()).isEqualTo(link.linkId());
        assertThat(jwt.getExpiresAt()).isEqualTo(CLOCK.instant().plus(Duration.ofMinutes(30)));

        Map<String, Object> row = jdbcTemplate.queryForMap("SELECT tenant_id, tutor_id FROM tutor_link WHERE id = ?", link.linkId());
        assertThat(row).containsEntry("tenant_id", schoolB).containsEntry("tutor_id", marta);
        assertThat(link.email()).isEqualTo("marta@loja.pt");
    }

    @Test
    void expiredRevokedOrUnknownLinkGives401WithSameMessage() {
        String revoked = issue(schoolA, rita).token();
        issue(schoolA, rita);
        String expiring = issue(schoolA, paulo).token();

        CLOCK.advance(Duration.ofDays(7).minusSeconds(1));
        assertThat(sessionStatus(expiring)).as("um segundo antes dos 7 dias").isEqualTo(HttpStatus.OK);
        CLOCK.advance(Duration.ofSeconds(1));

        Map<String, String> bodies = new HashMap<>();
        bodies.put("expirado", expiring);
        bodies.put("revogado", revoked);
        bodies.put("inventado", "token-que-ninguem-emitiu");
        bodies.put("vazio", "");
        for (Map.Entry<String, String> entry : bodies.entrySet()) {
            ResponseEntity<ProblemDetail> response = session(entry.getValue()).toEntity(ProblemDetail.class);
            assertThat(response.getStatusCode()).as(entry.getKey()).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(response.getBody().getDetail()).as(entry.getKey()).isEqualTo(INVALID_LINK);
        }
    }

    @Test
    void issuingNewLinkRevokesPreviousOne() {
        IssuedTutorLink first = issue(schoolA, rita);
        IssuedTutorLink otherTutor = issue(schoolA, paulo);
        assertThat(sessionStatus(first.token())).isEqualTo(HttpStatus.OK);

        IssuedTutorLink second = issue(schoolA, rita);

        assertThat(sessionStatus(first.token())).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(sessionStatus(second.token())).isEqualTo(HttpStatus.OK);
        assertThat(sessionStatus(otherTutor.token())).as("os links de outro tutor nao mudam").isEqualTo(HttpStatus.OK);
        assertThat(revokedAt(first.linkId())).isNotNull();
        assertThat(revokedAt(second.linkId())).isNull();
    }

    @Test
    void revokingLinkCutsOpenSessionBeforeThirtyMinutes() {
        IssuedTutorLink link = issue(schoolB, marta);
        String jwt = sessionToken(link.token());
        assertThat(tutorGet(jwt)).isEqualTo(HttpStatus.OK);

        CLOCK.advance(Duration.ofMinutes(5));
        issue(schoolB, marta);

        assertThat(decode(jwt).getExpiresAt()).isAfter(CLOCK.instant());
        assertThat(tutorGet(jwt)).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void tutorJwtIsRefusedAfterThirtyMinutes() {
        String jwt = sessionToken(issue(schoolB, marta).token());

        CLOCK.advance(Duration.ofMinutes(30).minusSeconds(1));
        assertThat(tutorGet(jwt)).isEqualTo(HttpStatus.OK);

        CLOCK.advance(Duration.ofSeconds(2));
        assertThat(tutorGet(jwt)).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void newLinkAlwaysAnswers202WithSameBodyAndOnlyIssuesForKnownTokens() {
        String expired = issue(schoolA, paulo).token();
        CLOCK.advance(Duration.ofDays(8));
        String valid = issue(schoolA, rita).token();
        // o link valido foi emitido ha mais de 15 minutos, por isso um pedido de link novo e atendido
        CLOCK.advance(Duration.ofMinutes(16));
        DELIVERIES.clear();

        for (String token : List.of(valid, expired, "token-que-ninguem-emitiu")) {
            ResponseEntity<String> response = newLink(Map.of("token", token));
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
            assertThat(response.getBody()).isEqualTo(NEW_LINK_BODY);
        }
        ResponseEntity<String> withoutToken = newLink(Map.of());
        assertThat(withoutToken.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(withoutToken.getBody()).isEqualTo(NEW_LINK_BODY);

        assertThat(DELIVERIES.all()).extracting(IssuedTutorLink::tutorId).containsExactlyInAnyOrder(rita, paulo);
        assertThat(DELIVERIES.deliveredTo(rita)).extracting(IssuedTutorLink::email).containsExactly("rita@oficina.pt");
        assertThat(DELIVERIES.deliveredTo(paulo)).extracting(IssuedTutorLink::email).containsExactly("paulo@oficina.pt");
        String ritaNew = DELIVERIES.deliveredTo(rita).getFirst().token();
        assertThat(sessionStatus(ritaNew)).isEqualTo(HttpStatus.OK);
        assertThat(sessionStatus(valid)).as("o link novo revoga o antigo").isEqualTo(HttpStatus.UNAUTHORIZED);

        // segundo pedido dentro dos 15 minutos, com o token antigo e com o novo: nenhum gera outro link
        CLOCK.advance(Duration.ofMinutes(14));
        assertThat(newLink(Map.of("token", valid)).getBody()).isEqualTo(NEW_LINK_BODY);
        assertThat(newLink(Map.of("token", ritaNew)).getBody()).isEqualTo(NEW_LINK_BODY);
        assertThat(DELIVERIES.deliveredTo(rita)).hasSize(1);

        CLOCK.advance(Duration.ofMinutes(1));
        newLink(Map.of("token", valid));
        assertThat(DELIVERIES.deliveredTo(rita)).as("passados os 15 minutos").hasSize(2);
    }

    @Test
    void tableNeverStoresTokenInClear() {
        List<String> tokens = List.of(
                issue(schoolA, rita).token(),
                issue(schoolA, rita).token(),
                issue(schoolB, marta).token());
        CLOCK.advance(Duration.ofMinutes(16));
        newLink(Map.of("token", tokens.getFirst()));
        List<String> all = DELIVERIES.all().stream().map(IssuedTutorLink::token).toList();
        assertThat(all).hasSize(4).containsAll(tokens);

        // cada linha inteira, com todas as colunas, como texto
        List<String> rows = jdbcTemplate.queryForList("SELECT l::text FROM tutor_link l", String.class);
        List<String> hashes = jdbcTemplate.queryForList("SELECT token_hash FROM tutor_link", String.class);

        assertThat(rows).hasSize(4);
        for (String token : all) {
            // 32 bytes em base64url sem padding
            assertThat(token).matches("[A-Za-z0-9_-]{43}");
            assertThat(rows).noneMatch(row -> row.contains(token));
            assertThat(hashes).contains(sha256Hex(token));
        }
    }

    // com os logs do Spring MVC, do Spring Security e do JdbcTemplate no nivel mais detalhado, o token nunca aparece.
    // O cliente HTTP do teste fica de fora: e ele que envia o token, nao a aplicacao
    @Test
    void tokenNeverAppearsInLogs(CapturedOutput output) {
        List<String> loggers = List.of("com.simaomonteiro.internshiplogbook", "org.springframework.web.servlet",
                "org.springframework.security", "org.springframework.jdbc");
        loggers.forEach(logger -> loggingSystem.setLogLevel(logger, LogLevel.TRACE));
        try {
            String token = issue(schoolB, marta).token();
            String jwt = sessionToken(token);
            tutorGet(jwt);
            CLOCK.advance(Duration.ofMinutes(16));
            newLink(Map.of("token", token));
            String renewed = DELIVERIES.deliveredTo(marta).getLast().token();
            issue(schoolB, marta);
            session(renewed).toBodilessEntity();

            assertThat(output.getAll()).contains("Link emitido para o tutor " + marta);
            assertThat(output.getAll()).contains("TutorLinkRequest[token=***]");
            for (IssuedTutorLink link : DELIVERIES.all()) {
                assertThat(output.getAll()).doesNotContain(link.token());
            }
        } finally {
            loggers.forEach(logger -> loggingSystem.setLogLevel(logger, null));
        }
    }

    private IssuedTutorLink issue(long tenantId, long tutorId) {
        CompanyTutor tutor = asTenant(tenantId, () -> tutors.findById(tutorId).orElseThrow());
        tutorLinkService.issue(tutor);
        return DELIVERIES.deliveredTo(tutorId).getLast();
    }

    private RestClient.ResponseSpec session(String token) {
        return api().post()
                .uri("/api/auth/tutor/session")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("token", token))
                .retrieve();
    }

    private HttpStatusCode sessionStatus(String token) {
        return session(token).toBodilessEntity().getStatusCode();
    }

    private String sessionToken(String token) {
        ResponseEntity<LoginResponse> response = session(token).toEntity(LoginResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody().accessToken();
    }

    private ResponseEntity<String> newLink(Map<String, String> body) {
        return api().post()
                .uri("/api/auth/tutor/new-link")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toEntity(String.class);
    }

    private HttpStatusCode tutorGet(String jwt) {
        return api().get()
                .uri("/api/tutor/internships")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                .retrieve()
                .toBodilessEntity()
                .getStatusCode();
    }

    private Object revokedAt(long linkId) {
        return jdbcTemplate.queryForObject("SELECT revoked_at FROM tutor_link WHERE id = ?", Object.class, linkId);
    }
}
