package com.simaomonteiro.internshiplogbook.outbox;

import java.util.UUID;

// o corpo pode levar o link do tutor, por isso nunca vai para o toString (e dai para um log)
public record OutgoingEmail(UUID outboxId, String to, String subject, String body) {

    @Override
    public String toString() {
        return "OutgoingEmail[outboxId=" + outboxId + ", to=" + to + ", subject=" + subject + ", body=***]";
    }
}
