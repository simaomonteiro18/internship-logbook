package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class AuthIT extends IntegrationTest {

    static final String INVALID_CREDENTIALS = "Email ou palavra-passe inválidos";

    long schoolA;
    long schoolB;
    long internId;
    long supervisorId;

    @BeforeEach
    void data() {
        schoolA = insertSchool("Escola A");
        schoolB = insertSchool("Escola B");
        internId = insertIntern(schoolB, "Ana Silva", "ana@escola-b.pt", "palavra-passe-da-ana");
        supervisorId = insertSupervisor(schoolA, "Carla Sousa", "carla@escola-a.pt", "palavra-passe-da-carla");
    }

    @Test
    void internLoginReturnsTokenWithInternRoleAndTenant() {
        ResponseEntity<LoginResponse> response = login("intern", "ana@escola-b.pt", "palavra-passe-da-ana")
                .toEntity(LoginResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().expiresIn()).isEqualTo(900);

        Jwt jwt = decode(response.getBody().accessToken());
        assertThat(jwt.getSubject()).isEqualTo(String.valueOf(internId));
        assertThat(jwt.getClaimAsString("role")).isEqualTo("INTERN");
        assertThat(jwt.<Number>getClaim("tenant_id").longValue()).isEqualTo(schoolB);
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(15));
        assertThat(jwt.getHeaders()).containsEntry("alg", "HS256");
    }

    @Test
    void supervisorLoginReturnsTokenWithSupervisorRoleAndTenant() {
        ResponseEntity<LoginResponse> response = login("supervisor", "carla@escola-a.pt", "palavra-passe-da-carla")
                .toEntity(LoginResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().expiresIn()).isEqualTo(900);

        Jwt jwt = decode(response.getBody().accessToken());
        assertThat(jwt.getSubject()).isEqualTo(String.valueOf(supervisorId));
        assertThat(jwt.getClaimAsString("role")).isEqualTo("SUPERVISOR");
        assertThat(jwt.<Number>getClaim("tenant_id").longValue()).isEqualTo(schoolA);
    }

    @Test
    void loginNormalizesEmail() {
        long anaId = insertIntern(schoolA, "Ana Pereira", "ana@escola.pt", "palavra-passe-da-ana");

        ResponseEntity<LoginResponse> response = login("intern", "Ana@Escola.PT ", "palavra-passe-da-ana")
                .toEntity(LoginResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(decode(response.getBody().accessToken()).getSubject()).isEqualTo(String.valueOf(anaId));
    }

    @Test
    void wrongPasswordAndUnknownEmailGiveSame401() {
        ResponseEntity<ProblemDetail> wrongPassword = login("intern", "ana@escola-b.pt", "palavra-passe-errada")
                .toEntity(ProblemDetail.class);
        ResponseEntity<ProblemDetail> unknownEmail = login("intern", "ninguem@escola-b.pt", "palavra-passe-da-ana")
                .toEntity(ProblemDetail.class);

        assertThat(wrongPassword.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unknownEmail.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(wrongPassword.getBody().getDetail()).isEqualTo(INVALID_CREDENTIALS);
        assertThat(unknownEmail.getBody()).isEqualTo(wrongPassword.getBody());
    }

    @Test
    void supervisorWrongPasswordAndUnknownEmailGiveSame401() {
        ResponseEntity<ProblemDetail> wrongPassword = login("supervisor", "carla@escola-a.pt", "palavra-passe-errada")
                .toEntity(ProblemDetail.class);
        ResponseEntity<ProblemDetail> unknownEmail = login("supervisor", "ninguem@escola-a.pt", "palavra-passe-da-carla")
                .toEntity(ProblemDetail.class);

        assertThat(wrongPassword.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unknownEmail.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(wrongPassword.getBody().getDetail()).isEqualTo(INVALID_CREDENTIALS);
        assertThat(unknownEmail.getBody()).isEqualTo(wrongPassword.getBody());
    }

    @Test
    void internEmailOnSupervisorEndpointGives401() {
        ResponseEntity<ProblemDetail> response = login("supervisor", "ana@escola-b.pt", "palavra-passe-da-ana")
                .toEntity(ProblemDetail.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody().getDetail()).isEqualTo(INVALID_CREDENTIALS);
    }

    // o PostgreSQL recusa o caracter NUL num texto, por isso a pesquisa do email rebenta com um erro inesperado
    @Test
    void unexpectedErrorDuringLoginGives500() {
        ResponseEntity<String> response = login("intern", "ana\u0000@escola-b.pt", "palavra-passe-da-ana")
                .toEntity(String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).doesNotContain("SELECT", "invalid byte sequence");
    }

    @Test
    void blankPasswordGives400() {
        ResponseEntity<String> response = login("intern", "ana@escola-b.pt", "").toEntity(String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private Jwt decode(String token) {
        return NimbusJwtDecoder.withSecretKey(secretKey(JWT_SECRET)).build().decode(token);
    }
}
