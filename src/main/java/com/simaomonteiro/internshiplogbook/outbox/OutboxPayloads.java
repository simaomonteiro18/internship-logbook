package com.simaomonteiro.internshiplogbook.outbox;

import java.time.LocalDate;

// o que fica no payload JSONB de cada tipo: so ids e textos que nao sao segredo, nunca um token nem um email
final class OutboxPayloads {

    private OutboxPayloads() {
    }

    record TutorLink(long tutorId) {
    }

    // o dia e o motivo ficam como estavam no momento: o motivo da rejeicao e limpo quando o registo volta a ser submetido
    record RegistryNotice(long registryId, long internshipId, LocalDate workDate, String reason) {
    }
}
