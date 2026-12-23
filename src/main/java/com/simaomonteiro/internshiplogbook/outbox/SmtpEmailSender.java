package com.simaomonteiro.internshiplogbook.outbox;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

@Component
class SmtpEmailSender implements EmailSender {

    private final JavaMailSender mailSender;
    private final String from;

    SmtpEmailSender(JavaMailSender mailSender, @Value("${app.mail.from}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Override
    public void send(OutgoingEmail email) {
        mailSender.send(message -> {
            MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(email.to());
            helper.setSubject(email.subject());
            helper.setText(email.body());
            // o SMTP nao tem chave de idempotencia: com o id da linha no Message-ID, um reenvio leva o mesmo Message-ID
            // e o duplicado reconhece-se (decisao 5). O JavaMailSenderImpl mantem um Message-ID definido aqui
            message.setHeader("Message-ID", messageId(email.outboxId()));
        });
    }

    static String messageId(UUID outboxId) {
        return "<outbox-" + outboxId + "@internship-logbook>";
    }
}
