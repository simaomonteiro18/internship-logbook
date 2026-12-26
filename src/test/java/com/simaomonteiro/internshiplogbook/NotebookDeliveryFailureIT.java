package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

import com.simaomonteiro.internshiplogbook.outbox.Outbox;
import com.simaomonteiro.internshiplogbook.storage.NotebookStorage;
import com.simaomonteiro.internshiplogbook.storage.NotebookStorageException;
import com.zaxxer.hikari.HikariDataSource;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

// contexto proprio: o armazenamento e o outbox sao os verdadeiros, mas podem falhar ou esperar quando o teste quer
@ExtendWith(OutputCaptureExtension.class)
class NotebookDeliveryFailureIT extends NotebookDeliveryTestBase {

    @MockitoSpyBean
    NotebookStorage storage;

    @MockitoSpyBean
    Outbox outbox;

    @Autowired
    HikariDataSource dataSource;

    // as duas so avancam depois de as duas terem passado a primeira verificacao e chegado ao upload
    @Test
    void ofTwoSimultaneousDeliveriesOnlyOneIsRecorded(CapturedOutput output) throws Exception {
        CyclicBarrier bothUploading = new CyclicBarrier(2);
        doAnswer(invocation -> {
            bothUploading.await(30, TimeUnit.SECONDS);
            return invocation.callRealMethod();
        }).when(storage).put(anyString(), any());

        List<ResponseEntity<Map<String, Object>>> responses;
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<ResponseEntity<Map<String, Object>>> first = executor.submit(() -> deliver());
            Future<ResponseEntity<Map<String, Object>>> second = executor.submit(() -> deliver());
            responses = List.of(first.get(60, TimeUnit.SECONDS), second.get(60, TimeUnit.SECONDS));
        }

        assertThat(responses).extracting(ResponseEntity::getStatusCode)
                .containsExactlyInAnyOrder(HttpStatus.CREATED, HttpStatus.CONFLICT);
        assertThat(deliveryRows()).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("version", 1).containsEntry("status", "ENTREGUE"));
        assertThat(outboxCount()).as("so os emails de uma entrega").isEqualTo(2);
        assertThat(keys()).hasSize(2);
        assertOrphanIsLogged(output, orphan());
    }

    @Test
    void failedUploadLeavesNoRowAndNoEmails(CapturedOutput output) {
        AtomicInteger connectionsDuringUpload = new AtomicInteger(-1);
        doAnswer(invocation -> {
            connectionsDuringUpload.set(dataSource.getHikariPoolMXBean().getActiveConnections());
            throw new NotebookStorageException("falha de teste", null);
        }).when(storage).put(anyString(), any());

        ResponseEntity<Map<String, Object>> response = deliver();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody().get("detail")).isEqualTo("Não foi possível guardar o caderno. Tenta outra vez.");
        assertThat(connectionsDuringUpload).as("o upload corre sem ligacao a base de dados").hasValue(0);
        assertThat(deliveryRows()).isEmpty();
        assertThat(outboxCount()).isZero();
        assertThat(output.getOut()).contains("schools/" + schoolA + "/internships/" + internship + "/");

        Mockito.reset(storage);
        assertThat(deliver().getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    // a falha vem depois de a linha da entrega e as mensagens estarem gravadas na transacao
    @Test
    void failedTransactionLeavesOnlyTheFileAndTheInternCanTryAgain(CapturedOutput output) {
        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new IllegalStateException("falha de teste");
        }).when(outbox).notebookDelivered(anyLong(), anyLong(), anyLong(), anyInt(), any(), anyString());

        assertThat(deliver().getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);

        assertThat(deliveryRows()).isEmpty();
        assertThat(outboxCount()).isZero();
        assertThat(keys()).hasSize(1);
        String orphan = keys().getFirst();
        assertOrphanIsLogged(output, orphan);

        Mockito.reset(outbox);
        ResponseEntity<Map<String, Object>> retry = deliver();
        assertThat(retry.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(retry.getBody()).containsEntry("version", 1);
        assertThat(outboxCount()).isEqualTo(2);
        assertThat(keys()).hasSize(2).contains(orphan);
    }

    // o tutor reverte um registo durante o upload: nao falta nada, mas o PDF tem horas que ja nao contam
    @Test
    void notebookThatChangedDuringTheUploadIsNotDelivered(CapturedOutput output) {
        doAnswer(invocation -> {
            jdbcTemplate.update("UPDATE hour_registry SET status = 'REVERSED'");
            return invocation.callRealMethod();
        }).when(storage).put(anyString(), any());

        ResponseEntity<Map<String, Object>> response = deliver();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().get("detail"))
                .isEqualTo("O caderno mudou enquanto estava a ser gerado. Tenta outra vez.");
        assertThat(deliveryRows()).isEmpty();
        assertThat(outboxCount()).isZero();
        assertOrphanIsLogged(output, keys().getFirst());
    }

    @Test
    void templateThatCannotBeReadFromS3Gives503AndIsNeverReplacedByTheOneInTheJar(CapturedOutput output) {
        String key = "templates/school-" + schoolA + "/caderno.html";
        useTemplate(schoolA, key);
        doThrow(new NotebookStorageException("falha de teste", null)).when(storage).get(key);

        ResponseEntity<Map<String, Object>> response = deliver();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody().get("detail"))
                .isEqualTo("Não foi possível carregar o modelo do caderno da tua escola. Tenta mais tarde.");
        assertThat(deliveryRows()).isEmpty();
        assertThat(outboxCount()).isZero();
        assertThat(keys()).isEmpty();
        assertThat(output.getOut().lines().filter(line -> line.contains("ERROR")))
                .anyMatch(line -> line.contains("escola " + schoolA) && line.contains(key));
    }

    private String orphan() {
        List<Object> recorded = deliveryRows().stream().map(row -> row.get("s3_key")).toList();
        return keys().stream().filter(key -> !recorded.contains(key)).findFirst().orElseThrow();
    }

    private static void assertOrphanIsLogged(CapturedOutput output, String key) {
        assertThat(output.getOut().lines().filter(line -> line.contains("WARN"))).anyMatch(line -> line.contains(key));
    }
}
