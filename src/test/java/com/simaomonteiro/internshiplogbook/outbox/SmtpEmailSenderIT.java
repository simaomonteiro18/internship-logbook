package com.simaomonteiro.internshiplogbook.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

// o mesmo Mailpit do docker-compose.yml, com o SMTP a serio: prova o Message-ID que chega ao servidor
@Testcontainers
class SmtpEmailSenderIT {

    static final int SMTP_PORT = 1025;
    static final int API_PORT = 8025;

    @Container
    static final GenericContainer<?> MAILPIT = new GenericContainer<>(DockerImageName.parse("axllent/mailpit:v1.35.1"))
            .withExposedPorts(SMTP_PORT, API_PORT)
            .waitingFor(Wait.forHttp("/readyz").forPort(API_PORT));

    static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    @Test
    void deliversToMailpitWithOutboxMessageId() {
        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        mailSender.setHost(MAILPIT.getHost());
        mailSender.setPort(MAILPIT.getMappedPort(SMTP_PORT));
        EmailSender sender = new SmtpEmailSender(mailSender, "nao-responder@internship-logbook.local");
        UUID outboxId = UUID.randomUUID();

        sender.send(new OutgoingEmail(outboxId, "ana@escola-a.pt", "Registo de horas rejeitado",
                "Olá Ana Silva,\n\nO registo de horas do dia 14/09/2026 foi rejeitado pelo tutor da empresa.\n"));

        RestClient api = RestClient.create("http://" + MAILPIT.getHost() + ":" + MAILPIT.getMappedPort(API_PORT));
        List<Map<String, Object>> messages = list(api.get().uri("/api/v1/messages").retrieve().body(JSON).get("messages"));
        assertThat(messages).hasSize(1);
        String mailpitId = (String) messages.getFirst().get("ID");

        Map<String, Object> message = api.get().uri("/api/v1/message/{id}", mailpitId).retrieve().body(JSON);
        assertThat(message.get("MessageID")).isEqualTo("outbox-" + outboxId + "@internship-logbook");
        assertThat(message.get("Subject")).isEqualTo("Registo de horas rejeitado");
        assertThat(list(message.get("To"))).extracting(to -> to.get("Address")).containsExactly("ana@escola-a.pt");
        assertThat(((Map<?, ?>) message.get("From")).get("Address")).isEqualTo("nao-responder@internship-logbook.local");
        assertThat((String) message.get("Text")).contains("Olá Ana Silva", "14/09/2026");

        // o cabecalho tal como chegou ao servidor, com os <> que o Message-ID tem no email
        Map<String, Object> headers = api.get().uri("/api/v1/message/{id}/headers", mailpitId).retrieve().body(JSON);
        assertThat(headers.get("Message-Id")).isEqualTo(List.of("<outbox-" + outboxId + "@internship-logbook>"));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Object value) {
        return (List<Map<String, Object>>) value;
    }
}
