package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

class InternListIT extends IntegrationTest {

    record InternView(Long id, String name, String email) {
    }

    long schoolA;
    long schoolB;

    @BeforeEach
    void data() {
        schoolA = insertSchool("Escola A");
        schoolB = insertSchool("Escola B");
        insertIntern(schoolA, "Ana Silva", "ana@escola-a.pt", "palavra-passe-da-ana");
        insertIntern(schoolA, "Rui Lopes", "rui@escola-a.pt", "palavra-passe-do-rui");
        insertIntern(schoolB, "Bruno Costa", "bruno@escola-b.pt", "palavra-passe-do-bruno");
        insertSupervisor(schoolA, "Carla Sousa", "carla@escola-a.pt", "palavra-passe-da-carla");
        insertSupervisor(schoolB, "Diogo Reis", "diogo@escola-b.pt", "palavra-passe-do-diogo");
    }

    @Test
    void withoutTokenGives401() {
        ResponseEntity<String> response = api().get().uri("/api/interns").retrieve().toEntity(String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void withExpiredTokenGives401() {
        Instant issuedAt = CLOCK.instant().minus(1, ChronoUnit.HOURS);
        String expired = signedToken(JWT_SECRET, issuedAt, issuedAt.plus(15, ChronoUnit.MINUTES));

        assertThat(listInterns(expired).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void withTokenSignedWithAnotherSecretGives401() {
        Instant now = CLOCK.instant();
        String forged = signedToken("outro-segredo-com-mais-de-32-bytes-tambem", now, now.plus(15, ChronoUnit.MINUTES));

        assertThat(listInterns(forged).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    // so o MutableClock anda: se o decoder usasse a hora do sistema, o token seria aceite nos dois pedidos
    @Test
    void accessTokenIsAcceptedAtFourteenMinutesAndRefusedAtSixteen() {
        String token = accessToken("supervisor", "carla@escola-a.pt", "palavra-passe-da-carla");

        CLOCK.advance(Duration.ofMinutes(14));
        assertThat(listInterns(token).getStatusCode()).isEqualTo(HttpStatus.OK);

        CLOCK.advance(Duration.ofMinutes(2));
        assertThat(listInterns(token).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void withInternTokenGives403() {
        String token = accessToken("intern", "ana@escola-a.pt", "palavra-passe-da-ana");

        assertThat(listInterns(token).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void supervisorOnlySeesInternsOfOwnSchool() {
        String tokenA = accessToken("supervisor", "carla@escola-a.pt", "palavra-passe-da-carla");
        String tokenB = accessToken("supervisor", "diogo@escola-b.pt", "palavra-passe-do-diogo");

        ResponseEntity<InternView[]> responseA = listInterns(tokenA, InternView[].class);
        ResponseEntity<InternView[]> responseB = listInterns(tokenB, InternView[].class);

        assertThat(responseA.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(responseA.getBody()).extracting(InternView::name).containsExactly("Ana Silva", "Rui Lopes");
        assertThat(responseB.getBody()).extracting(InternView::name).containsExactly("Bruno Costa");
    }

    @Test
    void ignoresTenantSentInRequest() {
        String tokenA = accessToken("supervisor", "carla@escola-a.pt", "palavra-passe-da-carla");

        ResponseEntity<InternView[]> response = api().get()
                .uri("/api/interns?tenantId={b}&tenant_id={b}", schoolB, schoolB)
                .header("Authorization", "Bearer " + tokenA)
                .header("X-Tenant-Id", String.valueOf(schoolB))
                .header("tenant_id", String.valueOf(schoolB))
                .retrieve()
                .toEntity(InternView[].class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).extracting(InternView::name).containsExactly("Ana Silva", "Rui Lopes");
    }

    private ResponseEntity<String> listInterns(String token) {
        return listInterns(token, String.class);
    }

    private <T> ResponseEntity<T> listInterns(String token, Class<T> type) {
        return api().get()
                .uri("/api/interns")
                .header("Authorization", "Bearer " + token)
                .retrieve()
                .toEntity(type);
    }

    // token de professor da escola A, valido em tudo menos no segredo ou nas datas que o teste escolhe
    private String signedToken(String secret, Instant issuedAt, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject("1")
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim("role", "SUPERVISOR")
                .claim("tenant_id", schoolA)
                .build();
        return NimbusJwtEncoder.withSecretKey(secretKey(secret)).build()
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
