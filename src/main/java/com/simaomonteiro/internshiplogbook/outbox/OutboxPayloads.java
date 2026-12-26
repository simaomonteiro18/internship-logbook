package com.simaomonteiro.internshiplogbook.outbox;

import com.simaomonteiro.internshiplogbook.auth.Role;
import java.time.Instant;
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

    // uma linha por destinatario, o estagiario (INTERN) e o professor (SUPERVISOR), para o reenvio a um nao repetir o do
    // outro. O hash vai no email para haver uma prova fora do sistema (decisao 7)
    record NotebookDelivered(long deliveryId, long internshipId, Role recipient, int version, Instant deliveredAt,
                             String sha256) {
    }
}
