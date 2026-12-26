package com.simaomonteiro.internshiplogbook;

import com.simaomonteiro.internshiplogbook.outbox.EmailSender;
import com.simaomonteiro.internshiplogbook.outbox.OutgoingEmail;
import com.simaomonteiro.internshiplogbook.security.TokenClaims;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.MinIOContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

// um so contentor de cada servico e um so contexto Spring para todos os testes de integracao
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class IntegrationTest {

    static final String JWT_SECRET = "segredo-dos-testes-com-mais-de-32-bytes";

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    // o mesmo Silo do docker-compose.yml, em vez da imagem do MinIO, que foi removida
    static final MinIOContainer SILO = new MinIOContainer(DockerImageName.parse(
            "pgsty/silo:RELEASE.2026-12-16T00-00-00Z"
                    + "@sha256:e4c99e238f95c277084ff4ea3d1767cda5cd53739d1405d86f5bb6cfa5022d8f")
            .asCompatibleSubstituteFor("minio/minio"));

    static final String BUCKET = "cadernos-dos-testes";

    // a aplicacao nao cria buckets, por isso criam-no os testes
    static {
        POSTGRES.start();
        SILO.start();
        try (S3Client s3 = s3Client()) {
            s3.createBucket(request -> request.bucket(BUCKET));
        }
    }

    // cliente independente do da aplicacao, para ver e alterar o que esta no bucket
    static S3Client s3Client() {
        return S3Client.builder()
                .endpointOverride(URI.create(SILO.getS3URL()))
                .region(Region.US_EAST_1)
                .forcePathStyle(true)
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(SILO.getUserName(), SILO.getPassword())))
                .build();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("jwt.secret", () -> JWT_SECRET);
        registry.add("s3.endpoint", SILO::getS3URL);
        registry.add("s3.path-style", () -> true);
        registry.add("s3.bucket", () -> BUCKET);
        registry.add("s3.access-key", SILO::getUserName);
        registry.add("s3.secret-key", SILO::getPassword);
        // os testes chamam os jobs diretamente; agendados, corriam a meio de um teste
        registry.add("outbox.cron", () -> "-");
        registry.add("reminders.cron", () -> "-");
        registry.add("cleanup.cron", () -> "-");
        registry.add("notebook.orphans.cron", () -> "-");
    }

    @Value("${local.server.port}")
    int port;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    static final Instant START = Instant.parse("2026-09-14T09:00:00Z");
    static final MutableClock CLOCK = new MutableClock(START);

    // substitui o Clock da aplicacao em todos os testes de integracao, para continuarem a partilhar o mesmo contexto
    @TestBean(methodName = "testClock")
    Clock clock;

    static Clock testClock() {
        return CLOCK;
    }

    static final RecordingEmailSender EMAILS = new RecordingEmailSender();

    @TestBean(methodName = "testEmailSender")
    EmailSender emailSender;

    static EmailSender testEmailSender() {
        return EMAILS;
    }

    @BeforeEach
    void resetClock() {
        CLOCK.set(START);
    }

    @BeforeEach
    void clearEmails() {
        EMAILS.clear();
    }

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("TRUNCATE school, intern, school_supervisor, refresh_token, company, company_tutor, internship, "
                + "tutor_link, hour_registry, outbox_message, job_run, weekly_activity, notebook_final_section, "
                + "notebook_delivery, notebook_reopening "
                + "RESTART IDENTITY CASCADE");
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    static SecretKey secretKey(String secret) {
        return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    // decoder independente do da aplicacao, para provar que o token vem assinado com o JWT_SECRET
    protected static Jwt decode(String token) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(secretKey(JWT_SECRET)).build();
        JwtTimestampValidator timestamps = new JwtTimestampValidator(Duration.ZERO);
        timestamps.setClock(CLOCK);
        decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(timestamps));
        return decoder.decode(token);
    }

    // nao lanca excecao em 4xx e 5xx, para os testes verem o estado da resposta. O cliente e o do JDK: o Apache
    // HttpClient, que vem com o SDK da AWS, era o escolhido por omissao e repete sozinho um pedido que da 503
    protected RestClient api() {
        return RestClient.builder()
                .requestFactory(new JdkClientHttpRequestFactory())
                .baseUrl("http://localhost:" + port)
                .defaultStatusHandler(status -> true, (request, response) -> {
                })
                .build();
    }

    protected record LoginResponse(String accessToken, long expiresIn) {
    }

    protected RestClient.ResponseSpec login(String endpoint, String email, String password) {
        return api().post()
                .uri("/api/auth/{endpoint}/login", endpoint)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", email, "password", password))
                .retrieve();
    }

    protected String accessToken(String endpoint, String email, String password) {
        return login(endpoint, email, password).body(LoginResponse.class).accessToken();
    }

    // os dados de teste entram por SQL porque o repositorio so grava com uma escola na sessao
    protected long insertSchool(String name) {
        return jdbcTemplate.queryForObject("INSERT INTO school (name) VALUES (?) RETURNING id", Long.class, name);
    }

    protected long insertIntern(long tenantId, String name, String email, String password) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO intern (tenant_id, name, email, password_hash) VALUES (?, ?, ?, ?) RETURNING id",
                Long.class, tenantId, name, email, passwordEncoder.encode(password));
    }

    protected long insertSupervisor(long tenantId, String name, String email, String password) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO school_supervisor (tenant_id, name, email, password_hash) VALUES (?, ?, ?, ?) RETURNING id",
                Long.class, tenantId, name, email, passwordEncoder.encode(password));
    }

    protected long insertCompany(long tenantId, String name) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO company (tenant_id, name) VALUES (?, ?) RETURNING id", Long.class, tenantId, name);
    }

    protected long insertTutor(long tenantId, long companyId, String name, String email) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO company_tutor (tenant_id, company_id, name, email) VALUES (?, ?, ?, ?) RETURNING id",
                Long.class, tenantId, companyId, name, email);
    }

    protected long insertInternship(long tenantId, long internId, long supervisorId, long tutorId, long companyId,
                                    LocalDate startDate, LocalDate endDate, int requiredHours) {
        return jdbcTemplate.queryForObject("""
                        INSERT INTO internship
                            (tenant_id, intern_id, supervisor_id, tutor_id, company_id, start_date, end_date, required_hours)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                        """,
                Long.class, tenantId, internId, supervisorId, tutorId, companyId, startDate, endDate, requiredHours);
    }

    // link valido de 7 dias com um token que ninguem conhece: serve so para ter um validated_via_link_id
    protected long insertTutorLink(long tenantId, long tutorId) {
        return jdbcTemplate.queryForObject("""
                        INSERT INTO tutor_link (tenant_id, tutor_id, token_hash, expires_at, created_at)
                        VALUES (?, ?, ?, ?, ?) RETURNING id
                        """,
                Long.class, tenantId, tutorId, sha256Hex(UUID.randomUUID().toString()),
                CLOCK.instant().plus(Duration.ofDays(7)).atOffset(ZoneOffset.UTC),
                CLOCK.instant().atOffset(ZoneOffset.UTC));
    }

    private static final Pattern LINK_TOKEN = Pattern.compile("/validar#token=([A-Za-z0-9_-]{43})\\s");

    // o token do link do tutor, tirado do email como o tutor o tira ao clicar
    protected static String tokenIn(OutgoingEmail email) {
        Matcher matcher = LINK_TOKEN.matcher(email.body());
        if (!matcher.find()) {
            throw new AssertionError("O email nao tem um link do tutor: " + email.subject());
        }
        return matcher.group(1);
    }

    protected static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // poe na thread do teste a mesma autenticacao que o filtro do resource server poe num pedido com JWT
    protected <T> T asTenant(long tenantId, Supplier<T> action) {
        Jwt jwt = Jwt.withTokenValue("teste")
                .header("alg", "HS256")
                .claim(TokenClaims.TENANT_ID, tenantId)
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
        try {
            return action.get();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
