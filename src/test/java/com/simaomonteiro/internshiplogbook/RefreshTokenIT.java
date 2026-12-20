package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.client.RestClient;

class RefreshTokenIT extends IntegrationTest {

    static final String SESSION_EXPIRED = "Sessão inválida ou expirada. Inicie sessão novamente.";
    static final long SEVEN_DAYS = Duration.ofDays(7).toSeconds();

    // cabecalho Set-Cookie separado em nome, valor e atributos (chaves em minusculas)
    record SetCookie(String name, String value, Map<String, String> attributes) {

        static SetCookie parse(String header) {
            String[] parts = header.split(";");
            String[] nameValue = parts[0].trim().split("=", 2);
            Map<String, String> attributes = new LinkedHashMap<>();
            for (int i = 1; i < parts.length; i++) {
                String[] attribute = parts[i].trim().split("=", 2);
                attributes.put(attribute[0].toLowerCase(), attribute.length > 1 ? attribute[1] : "");
            }
            return new SetCookie(nameValue[0], nameValue[1], attributes);
        }

        long maxAge() {
            return Long.parseLong(attributes.get("max-age"));
        }
    }

    record Session(LoginResponse body, SetCookie cookie) {
    }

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
    void loginSetsRefreshCookieWithSecureAttributes() {
        for (Session session : List.of(loginAna(), loginCarla())) {
            SetCookie cookie = session.cookie();

            assertThat(cookie.name()).isEqualTo("refresh_token");
            assertThat(cookie.attributes()).containsKeys("httponly", "secure");
            assertThat(cookie.attributes()).containsEntry("samesite", "Strict");
            assertThat(cookie.attributes()).containsEntry("path", "/api/auth");
            assertThat(cookie.maxAge()).isEqualTo(SEVEN_DAYS);
            // 32 bytes em base64url sem padding
            assertThat(cookie.value()).matches("[A-Za-z0-9_-]{43}");
        }
    }

    @Test
    void refreshReturnsNewAccessTokenWithRoleAndTenantAndNewCookie() {
        Session ana = loginAna();
        Session carla = loginCarla();
        CLOCK.advance(Duration.ofMinutes(14));

        Session anaRefreshed = refreshOk(ana.cookie().value());
        Session carlaRefreshed = refreshOk(carla.cookie().value());

        Jwt anaJwt = decode(anaRefreshed.body().accessToken());
        assertThat(anaRefreshed.body().accessToken()).isNotEqualTo(ana.body().accessToken());
        assertThat(anaRefreshed.body().expiresIn()).isEqualTo(900);
        assertThat(anaJwt.getSubject()).isEqualTo(String.valueOf(internId));
        assertThat(anaJwt.getClaimAsString("role")).isEqualTo("INTERN");
        assertThat(anaJwt.<Number>getClaim("tenant_id").longValue()).isEqualTo(schoolB);
        assertThat(anaJwt.getIssuedAt()).isEqualTo(CLOCK.instant());

        Jwt carlaJwt = decode(carlaRefreshed.body().accessToken());
        assertThat(carlaJwt.getSubject()).isEqualTo(String.valueOf(supervisorId));
        assertThat(carlaJwt.getClaimAsString("role")).isEqualTo("SUPERVISOR");
        assertThat(carlaJwt.<Number>getClaim("tenant_id").longValue()).isEqualTo(schoolA);

        assertThat(anaRefreshed.cookie().value()).isNotEqualTo(ana.cookie().value());
        assertThat(anaRefreshed.cookie().attributes()).containsKeys("httponly", "secure");
        assertThat(anaRefreshed.cookie().attributes()).containsEntry("samesite", "Strict");
        assertThat(anaRefreshed.cookie().attributes()).containsEntry("path", "/api/auth");
        assertThat(anaRefreshed.cookie().maxAge()).isEqualTo(SEVEN_DAYS);
    }

    @Test
    void reusingUsedTokenGives401AndRevokesLatestToken() {
        String first = loginAna().cookie().value();
        String second = refreshOk(first).cookie().value();

        ResponseEntity<ProblemDetail> reuse = refresh(first).toEntity(ProblemDetail.class);

        assertThat(reuse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(reuse.getBody().getDetail()).isEqualTo(SESSION_EXPIRED);
        assertThat(refreshStatus(second)).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void reuseRevokesEveryOpenSessionOfTheUser() {
        String laptop = loginAna().cookie().value();
        String phone = loginAna().cookie().value();
        refreshOk(laptop);

        refresh(laptop).toBodilessEntity();

        assertThat(refreshStatus(phone)).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void tokenUnusedForMoreThanSevenDaysGives401() {
        String usedInTime = loginAna().cookie().value();
        String forgotten = loginAna().cookie().value();

        CLOCK.advance(Duration.ofDays(7).minusSeconds(1));
        assertThat(refreshStatus(usedInTime)).isEqualTo(HttpStatus.OK);

        CLOCK.advance(Duration.ofSeconds(2));
        assertThat(refreshStatus(forgotten)).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void regularRefreshesKeepSessionUntilThirtyDaysAfterLogin() {
        String cookie = loginAna().cookie().value();

        // cada token vale 7 dias, sem passar do dia 30: no dia 24 ja so vale 6
        for (int day = 6; day <= 24; day += 6) {
            CLOCK.advance(Duration.ofDays(6));
            Session session = refreshOk(cookie);
            long expected = Math.min(SEVEN_DAYS, Duration.ofDays(30 - day).toSeconds());
            assertThat(session.cookie().maxAge()).as("dia %d", day).isEqualTo(expected);
            cookie = session.cookie().value();
        }

        // dia 29: o novo token ja so vale ate ao fim do dia 30
        CLOCK.advance(Duration.ofDays(5));
        Session dayTwentyNine = refreshOk(cookie);
        assertThat(dayTwentyNine.cookie().maxAge()).isEqualTo(Duration.ofDays(1).toSeconds());

        // um segundo antes dos 30 dias ainda funciona
        CLOCK.advance(Duration.ofDays(1).minusSeconds(1));
        Session lastSecond = refreshOk(dayTwentyNine.cookie().value());
        assertThat(lastSecond.cookie().maxAge()).isEqualTo(1);

        CLOCK.advance(Duration.ofSeconds(1));
        assertThat(refreshStatus(lastSecond.cookie().value())).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void refreshAfterLogoutGives401() {
        String cookie = loginAna().cookie().value();

        ResponseEntity<Void> logout = logout(cookie);

        assertThat(logout.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        SetCookie cleared = SetCookie.parse(logout.getHeaders().getFirst(HttpHeaders.SET_COOKIE));
        assertThat(cleared.name()).isEqualTo("refresh_token");
        assertThat(cleared.value()).isEmpty();
        assertThat(cleared.maxAge()).isZero();
        assertThat(cleared.attributes()).containsEntry("path", "/api/auth");

        assertThat(refreshStatus(cookie)).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void logoutWorksWithoutCookieAndWithRevokedToken() {
        String cookie = loginAna().cookie().value();
        logout(cookie);

        assertThat(logout(cookie).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(logout(null).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(logout("token-que-nao-existe").getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    @Test
    void tableOnlyStoresHash() throws Exception {
        String first = loginAna().cookie().value();
        String second = refreshOk(first).cookie().value();
        String third = loginCarla().cookie().value();

        // cada linha inteira, com todas as colunas, como texto
        List<String> rows = jdbcTemplate.queryForList("SELECT r::text FROM refresh_token r", String.class);
        List<String> hashes = jdbcTemplate.queryForList("SELECT token_hash FROM refresh_token", String.class);

        assertThat(rows).hasSize(3);
        for (String cookie : List.of(first, second, third)) {
            assertThat(rows).noneMatch(row -> row.contains(cookie));
            assertThat(hashes).contains(sha256Hex(cookie));
        }
    }

    @Test
    void internAndSupervisorWithSameIdDoNotShareTokens() {
        // cada tabela tem a sua sequencia, por isso a Ana e a Carla sao ambas o id 1
        assertThat(internId).isEqualTo(supervisorId);

        String anaFirst = loginAna().cookie().value();
        String carla = loginCarla().cookie().value();
        String anaSecond = refreshOk(anaFirst).cookie().value();

        refresh(anaFirst).toBodilessEntity();

        assertThat(refreshStatus(anaSecond)).isEqualTo(HttpStatus.UNAUTHORIZED);
        Session carlaRefreshed = refreshOk(carla);
        Jwt carlaJwt = decode(carlaRefreshed.body().accessToken());
        assertThat(carlaJwt.getClaimAsString("role")).isEqualTo("SUPERVISOR");
        assertThat(carlaJwt.getSubject()).isEqualTo(String.valueOf(supervisorId));
        Integer carlaRevoked = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM refresh_token WHERE role = 'SUPERVISOR' AND revoked_at IS NOT NULL", Integer.class);
        assertThat(carlaRevoked).isZero();
    }

    @Test
    void refreshWithoutCookieOrWithUnknownTokenGives401() {
        ResponseEntity<ProblemDetail> withoutCookie = api().post()
                .uri("/api/auth/refresh")
                .retrieve()
                .toEntity(ProblemDetail.class);

        assertThat(withoutCookie.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(withoutCookie.getBody().getDetail()).isEqualTo(SESSION_EXPIRED);
        assertThat(refreshStatus("token-que-nao-existe")).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    // o refresh e chamado precisamente quando o access token ja expirou, e o frontend pode envia-lo na mesma
    @Test
    void refreshWorksWhenExpiredAccessTokenIsSent() {
        // login ha uma hora: o access token expirou ha 45 minutos, o refresh token ainda vale
        CLOCK.advance(Duration.ofHours(-1));
        Session ana = loginAna();
        CLOCK.advance(Duration.ofHours(1));

        ResponseEntity<LoginResponse> response = api().post()
                .uri("/api/auth/refresh")
                .header(HttpHeaders.COOKIE, "refresh_token=" + ana.cookie().value())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ana.body().accessToken())
                .retrieve()
                .toEntity(LoginResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void concurrentRefreshesWithSameTokenGiveOnlyOneNewSession() throws Exception {
        String cookie = loginAna().cookie().value();

        List<HttpStatusCode> statuses = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Callable<HttpStatusCode> call = () -> refreshStatus(cookie);
            List<Future<HttpStatusCode>> futures = executor.invokeAll(List.of(call, call));
            for (Future<HttpStatusCode> future : futures) {
                statuses.add(future.get());
            }
        }

        assertThat(statuses).containsExactlyInAnyOrder(HttpStatus.OK, HttpStatus.UNAUTHORIZED);
    }

    private Session loginAna() {
        return loginSession("intern", "ana@escola-b.pt", "palavra-passe-da-ana");
    }

    private Session loginCarla() {
        return loginSession("supervisor", "carla@escola-a.pt", "palavra-passe-da-carla");
    }

    private Session loginSession(String endpoint, String email, String password) {
        ResponseEntity<LoginResponse> response = login(endpoint, email, password).toEntity(LoginResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return session(response);
    }

    private RestClient.ResponseSpec refresh(String cookie) {
        return api().post()
                .uri("/api/auth/refresh")
                .header(HttpHeaders.COOKIE, "refresh_token=" + cookie)
                .retrieve();
    }

    private HttpStatusCode refreshStatus(String cookie) {
        return refresh(cookie).toBodilessEntity().getStatusCode();
    }

    private Session refreshOk(String cookie) {
        ResponseEntity<LoginResponse> response = refresh(cookie).toEntity(LoginResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return session(response);
    }

    private ResponseEntity<Void> logout(String cookie) {
        RestClient.RequestBodySpec request = api().post().uri("/api/auth/logout");
        if (cookie != null) {
            request.header(HttpHeaders.COOKIE, "refresh_token=" + cookie);
        }
        return request.retrieve().toBodilessEntity();
    }

    private static Session session(ResponseEntity<LoginResponse> response) {
        List<String> setCookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertThat(setCookies).hasSize(1);
        return new Session(response.getBody(), SetCookie.parse(setCookies.getFirst()));
    }

    private Jwt decode(String token) {
        return NimbusJwtDecoder.withSecretKey(secretKey(JWT_SECRET)).build().decode(token);
    }

    private static String sha256Hex(String value) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }
}
