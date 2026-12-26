package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.simaomonteiro.internshiplogbook.jobs.OrphanNotebooksJob;
import com.simaomonteiro.internshiplogbook.storage.NotebookStorage;
import com.simaomonteiro.internshiplogbook.storage.NotebookStorageException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.model.S3Object;

// a idade dos ficheiros vem do LastModified, que o Silo poe com a hora verdadeira: e o relogio da aplicacao que avanca
@ExtendWith(OutputCaptureExtension.class)
class OrphanNotebooksJobIT extends NotebookDeliveryTestBase {

    @Autowired
    OrphanNotebooksJob job;

    // o armazenamento e o verdadeiro, mas pode falhar ou esperar quando o teste quer
    @MockitoSpyBean
    NotebookStorage storage;

    @Test
    void deletesOldOrphansAndKeepsRecordedFilesAndTemplates(CapturedOutput output) {
        // a versao 1 fica SUBSTITUIDO, e o ficheiro dela tambem tem linha
        delivered();
        assertThat(reopen(internship, carla, Map.of("reason", "Corrigir")).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        delivered();
        List<String> kept = new ArrayList<>(keys());
        assertThat(kept).hasSize(2);
        kept.add(recordedFileOfAnotherSchool());
        String template = "templates/school-" + schoolA + "/antigo.html";
        put(template);
        kept.add(template);
        String orphan = putOrphan();
        makeEveryFileOlderThanOneDay();

        assertThat(job.deleteOrphans()).isTrue();

        assertThat(keys()).containsExactlyInAnyOrderElementsOf(kept);
        assertThat(output.getOut().lines().filter(line -> line.contains("INFO")))
                .anyMatch(line -> line.endsWith("Ficheiros orfaos apagados do S3: 1 [" + orphan + "]"));
    }

    @Test
    void orphanIsKeptUntilItHasMoreThan24Hours() {
        String orphan = putOrphan();
        Instant oneDayOld = lastModified(orphan).plus(Duration.ofHours(24));

        CLOCK.set(oneDayOld);
        job.deleteOrphans();
        assertThat(keys()).as("com 24 horas certas").containsExactly(orphan);

        CLOCK.set(oneDayOld.plusMillis(1));
        job.deleteOrphans();
        assertThat(keys()).as("com mais de 24 horas").isEmpty();
    }

    @Test
    void moreThan20OrphansDeleteNothingAnd20AreDeleted(CapturedOutput output) {
        List<String> orphans = IntStream.range(0, 21).mapToObj(i -> putOrphan()).toList();
        makeEveryFileOlderThanOneDay();

        assertThat(job.deleteOrphans()).isTrue();

        assertThat(keys()).containsExactlyInAnyOrderElementsOf(orphans);
        assertThat(output.getOut().lines().filter(line -> line.contains("ERROR")))
                .anyMatch(line -> line.contains("21 ficheiros orfaos no S3, mais do que o limite de 20"));
        assertThat(output).doesNotContain("Ficheiros orfaos apagados");

        s3.deleteObject(request -> request.bucket(BUCKET).key(orphans.getFirst()));
        job.deleteOrphans();

        assertThat(keys()).isEmpty();
        assertThat(output).contains("Ficheiros orfaos apagados do S3: 20 [");
    }

    // a segunda execucao comeca com a primeira presa a meio, ja com o lock
    @Test
    void ofTwoSimultaneousRunsOnlyOneWorks(CapturedOutput output) throws Exception {
        putOrphan();
        makeEveryFileOlderThanOneDay();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(invocation -> {
            entered.countDown();
            assertThat(release.await(30, TimeUnit.SECONDS)).isTrue();
            return invocation.callRealMethod();
        }).when(storage).list(anyString());

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            try {
                Future<Boolean> first = executor.submit(() -> job.deleteOrphans());
                assertThat(entered.await(10, TimeUnit.SECONDS)).as("a primeira execucao comecou").isTrue();

                assertThat(job.deleteOrphans()).isFalse();
                assertThat(keys()).hasSize(1);
                assertThat(output).contains("outra instancia tem o lock " + OrphanNotebooksJob.LOCK_KEY);

                release.countDown();
                assertThat(first.get(30, TimeUnit.SECONDS)).isTrue();
            } finally {
                release.countDown();
            }
        }
        verify(storage, times(1)).list(anyString());
        assertThat(keys()).isEmpty();
    }

    @Test
    void aFileThatCannotBeDeletedDoesNotStopTheOthers(CapturedOutput output) {
        String failing = putOrphan();
        String other = putOrphan();
        makeEveryFileOlderThanOneDay();
        doThrow(new NotebookStorageException("falha de teste", null)).when(storage).delete(failing);

        job.deleteOrphans();

        assertThat(keys()).containsExactly(failing);
        assertThat(output).contains("O ficheiro orfao " + failing + " nao foi apagado")
                .contains("Ficheiros orfaos apagados do S3: 1 [" + other + "]");
    }

    private String recordedFileOfAnotherSchool() {
        long schoolB = insertSchool("Escola B");
        long bruno = insertIntern(schoolB, "Bruno Costa", "bruno@escola-b.pt", "palavra-passe-do-bruno");
        long diogo = insertSupervisor(schoolB, "Diogo Reis", "diogo@escola-b.pt", "palavra-passe-do-diogo");
        long company = insertCompany(schoolB, "Loja SA");
        long marta = insertTutor(schoolB, company, "Marta Pinto", "marta@loja.pt");
        long internshipB = insertInternship(schoolB, bruno, diogo, marta, company, START_DATE, END_DATE, 100);
        String key = "schools/" + schoolB + "/internships/" + internshipB + "/" + UUID.randomUUID() + ".pdf";
        put(key);
        jdbcTemplate.update("""
                INSERT INTO notebook_delivery
                    (tenant_id, internship_id, version, s3_key, sha256, size_bytes, template_version, status, delivered_at)
                VALUES (?, ?, 1, ?, ?, 1000, 'default-v1', 'ENTREGUE', now())
                """, schoolB, internshipB, key, "a".repeat(64));
        return key;
    }

    private String putOrphan() {
        String key = "schools/" + schoolA + "/internships/" + internship + "/" + UUID.randomUUID() + ".pdf";
        put(key);
        return key;
    }

    private static void put(String key) {
        s3.putObject(request -> request.bucket(BUCKET).key(key), RequestBody.fromString("ficheiro de teste"));
    }

    private static Instant lastModified(String key) {
        return s3.listObjectsV2(request -> request.bucket(BUCKET).prefix(key)).contents().getFirst().lastModified();
    }

    private static void makeEveryFileOlderThanOneDay() {
        Instant newest = s3.listObjectsV2(request -> request.bucket(BUCKET)).contents().stream()
                .map(S3Object::lastModified).max(Instant::compareTo).orElseThrow();
        CLOCK.set(newest.plus(Duration.ofHours(25)));
    }
}
