package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;

import com.simaomonteiro.internshiplogbook.notebook.ClasspathNotebookTemplateSource;
import com.simaomonteiro.internshiplogbook.notebook.NotebookTemplate;
import com.simaomonteiro.internshiplogbook.notebook.NotebookTemplateSource;
import com.zaxxer.hikari.HikariDataSource;
import java.time.LocalDate;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;

// contexto proprio, com uma so vaga e pouca espera
@TestPropertySource(properties = {"notebook.pdf.max-concurrent=1", "notebook.pdf.acquire-timeout=200ms"})
class NotebookPreviewCapacityIT extends IntegrationTest {

    // o template e lido ja com a vaga ocupada, por isso serve para prender ou fazer falhar uma geracao
    static final class ControlledTemplateSource implements NotebookTemplateSource {

        private final NotebookTemplateSource real = new ClasspathNotebookTemplateSource();
        private volatile Supplier<NotebookTemplate> behaviour = this::fromJar;

        @Override
        public NotebookTemplate load(long schoolId) {
            return behaviour.get();
        }

        private NotebookTemplate fromJar() {
            return real.load(1);
        }

        void normal() {
            behaviour = this::fromJar;
        }

        void failing() {
            behaviour = () -> {
                throw new IllegalStateException("falha de teste");
            };
        }

        void holding(CountDownLatch entered, CountDownLatch release) {
            behaviour = () -> {
                entered.countDown();
                try {
                    if (!release.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("o teste nao libertou a geracao");
                    }
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
                return fromJar();
            };
        }
    }

    static final ControlledTemplateSource TEMPLATES = new ControlledTemplateSource();

    @TestBean(methodName = "testTemplates")
    NotebookTemplateSource templates;

    static NotebookTemplateSource testTemplates() {
        return TEMPLATES;
    }

    @Autowired
    HikariDataSource dataSource;

    long internship;
    String ana;

    @BeforeEach
    void data() {
        long school = insertSchool("Escola A");
        long anaId = insertIntern(school, "Ana Silva", "ana@escola-a.pt", "palavra-passe-da-ana");
        long carla = insertSupervisor(school, "Carla Sousa", "carla@escola-a.pt", "palavra-passe-da-carla");
        long company = insertCompany(school, "Oficina Lda");
        long tutor = insertTutor(school, company, "Rita Gomes", "rita@oficina.pt");
        internship = insertInternship(school, anaId, carla, tutor, company,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 300);
        ana = accessToken("intern", "ana@escola-a.pt", "palavra-passe-da-ana");
    }

    @AfterEach
    void restoreTemplates() {
        TEMPLATES.normal();
    }

    @Test
    void secondRequestGets503WhileTheOnlySlotIsTakenAndPassesAfterwards() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        TEMPLATES.holding(entered, release);

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            try {
                Future<ResponseEntity<byte[]>> first = executor.submit(() -> preview(byte[].class));
                assertThat(entered.await(10, TimeUnit.SECONDS)).as("a primeira geracao comecou").isTrue();
                // a transacao da leitura ja fechou: a geracao presa nao segura nenhuma ligacao a base de dados
                assertThat(dataSource.getHikariPoolMXBean().getActiveConnections()).isZero();

                ResponseEntity<ProblemDetail> second = preview(ProblemDetail.class);

                assertThat(second.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                assertThat(second.getHeaders().get(HttpHeaders.RETRY_AFTER)).containsExactly("5");
                assertThat(second.getBody().getDetail())
                        .isEqualTo("O servidor está ocupado a gerar cadernos. Tenta outra vez dentro de alguns segundos.");

                release.countDown();
                assertThat(first.get(30, TimeUnit.SECONDS).getStatusCode()).isEqualTo(HttpStatus.OK);
            } finally {
                release.countDown();
            }
        }

        TEMPLATES.normal();
        assertThat(preview(byte[].class).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void failedGenerationReleasesTheSlot() {
        TEMPLATES.failing();
        // com uma so vaga, se a primeira falha a perdesse a segunda ja dava 503
        assertThat(preview(String.class).getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(preview(String.class).getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);

        TEMPLATES.normal();
        assertThat(preview(byte[].class).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private <T> ResponseEntity<T> preview(Class<T> type) {
        return api().get()
                .uri("/api/internships/{i}/notebook/preview", internship)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
                .accept(MediaType.APPLICATION_PDF)
                .retrieve()
                .toEntity(type);
    }
}
