package com.simaomonteiro.internshiplogbook.outbox;

import com.simaomonteiro.internshiplogbook.auth.IssuedTutorLink;
import com.simaomonteiro.internshiplogbook.auth.TutorLinkService;
import com.simaomonteiro.internshiplogbook.company.CompanyTutor;
import com.simaomonteiro.internshiplogbook.company.CompanyTutorRepository;
import com.simaomonteiro.internshiplogbook.crosstenant.OutboxReservation.ReservedOutboxMessage;
import com.simaomonteiro.internshiplogbook.intern.Intern;
import com.simaomonteiro.internshiplogbook.intern.InternRepository;
import com.simaomonteiro.internshiplogbook.internship.Internship;
import com.simaomonteiro.internshiplogbook.internship.InternshipRepository;
import com.simaomonteiro.internshiplogbook.outbox.OutboxPayloads.NotebookDelivered;
import com.simaomonteiro.internshiplogbook.outbox.OutboxPayloads.RegistryNotice;
import com.simaomonteiro.internshiplogbook.outbox.OutboxPayloads.TutorLink;
import com.simaomonteiro.internshiplogbook.supervisor.SchoolSupervisor;
import com.simaomonteiro.internshiplogbook.supervisor.SchoolSupervisorRepository;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

// monta o email de uma linha do outbox. Corre ja com a escola da linha (TenantScope), por isso as leituras passam pelo
// @TenantId. O destinatario e lido agora, e nao quando a linha foi gravada: um email alterado entretanto fica certo
@Component
class OutboxEmails {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DAY_AND_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm");

    private final CompanyTutorRepository tutors;
    private final InternshipRepository internships;
    private final InternRepository interns;
    private final SchoolSupervisorRepository supervisors;
    private final TutorLinkService tutorLinkService;
    private final TransactionTemplate readOnly;
    private final JsonMapper json;
    private final Clock clock;
    private final String baseUrl;

    OutboxEmails(CompanyTutorRepository tutors, InternshipRepository internships, InternRepository interns,
                 SchoolSupervisorRepository supervisors, TutorLinkService tutorLinkService,
                 PlatformTransactionManager transactionManager, JsonMapper json, Clock clock,
                 @Value("${app.base-url}") String baseUrl) {
        this.tutors = tutors;
        this.internships = internships;
        this.interns = interns;
        this.supervisors = supervisors;
        this.tutorLinkService = tutorLinkService;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
        this.json = json;
        this.clock = clock;
        this.baseUrl = baseUrl;
    }

    OutgoingEmail compose(ReservedOutboxMessage message) {
        return switch (message.type()) {
            case TUTOR_LINK -> tutorLink(message);
            case REGISTRY_REJECTED -> registryRejected(message);
            case REGISTRY_REVERSED -> registryReversed(message);
            case NOTEBOOK_DELIVERED -> notebookDelivered(message);
        };
    }

    // o link e criado aqui, e nao quando a linha foi gravada, para o token nunca ficar no outbox. O issue faz commit
    // antes de o email sair: um email nunca leva um link que a base de dados nao tem
    private OutgoingEmail tutorLink(ReservedOutboxMessage message) {
        TutorLink payload = json.readValue(message.payload(), TutorLink.class);
        CompanyTutor tutor = read(() -> tutors.findById(payload.tutorId())
                .orElseThrow(() -> new IllegalStateException("O tutor " + payload.tutorId() + " não existe")));
        IssuedTutorLink link = tutorLinkService.issue(tutor);
        // no fragmento, e nao num parametro: o browser nao envia o fragmento ao servidor, e o token nao chega a nenhum log
        String url = baseUrl + "/validar#token=" + link.token();
        String body = """
                Olá %s,

                Para validar os registos de horas dos seus estagiários, abra este link:

                %s

                O link é válido até %s. Se pedir um link novo, este deixa de funcionar.

                Não partilhe este link: dá acesso à validação das horas dos seus estagiários.
                """.formatted(tutor.getName(), url, link.expiresAt().atZone(clock.getZone()).format(DAY_AND_TIME));
        return new OutgoingEmail(message.id(), tutor.getEmail(), "Link para validar as horas dos estagiários", body);
    }

    private OutgoingEmail registryRejected(ReservedOutboxMessage message) {
        RegistryNotice payload = json.readValue(message.payload(), RegistryNotice.class);
        Intern intern = internOf(payload.internshipId());
        String body = """
                Olá %s,

                O registo de horas do dia %s foi rejeitado pelo tutor da empresa.

                Motivo: %s

                Corrija o registo e submeta-o de novo.
                """.formatted(intern.getName(), payload.workDate().format(DAY), payload.reason());
        return new OutgoingEmail(message.id(), intern.getEmail(), "Registo de horas rejeitado", body);
    }

    private OutgoingEmail registryReversed(ReservedOutboxMessage message) {
        RegistryNotice payload = json.readValue(message.payload(), RegistryNotice.class);
        Intern intern = internOf(payload.internshipId());
        String body = """
                Olá %s,

                O registo de horas do dia %s, que já estava aprovado, foi revertido pelo tutor da empresa e deixou de contar para o total de horas.

                Motivo: %s

                Se trabalhou nesse dia, crie um registo novo com as horas certas e submeta-o.
                """.formatted(intern.getName(), payload.workDate().format(DAY), payload.reason());
        return new OutgoingEmail(message.id(), intern.getEmail(), "Registo de horas revertido", body);
    }

    private OutgoingEmail notebookDelivered(ReservedOutboxMessage message) {
        NotebookDelivered payload = json.readValue(message.payload(), NotebookDelivered.class);
        Intern intern = internOf(payload.internshipId());
        String name;
        String email;
        switch (payload.recipient()) {
            case INTERN -> {
                name = intern.getName();
                email = intern.getEmail();
            }
            case SUPERVISOR -> {
                SchoolSupervisor supervisor = supervisorOf(payload.internshipId());
                name = supervisor.getName();
                email = supervisor.getEmail();
            }
            default -> throw new IllegalStateException("Destinatário inesperado: " + payload.recipient());
        }
        String body = """
                Olá %s,

                O caderno de estágio de %s foi entregue.

                Versão: %d
                Data: %s (hora de Lisboa)
                SHA-256: %s

                Guarde este email: o SHA-256 identifica o ficheiro PDF entregue e permite provar que não foi alterado.
                """.formatted(name, intern.getName(), payload.version(),
                payload.deliveredAt().atZone(clock.getZone()).format(DAY_AND_TIME), payload.sha256());
        return new OutgoingEmail(message.id(), email,
                "Caderno de estágio entregue (versão " + payload.version() + ")", body);
    }

    private SchoolSupervisor supervisorOf(long internshipId) {
        return read(() -> {
            Internship internship = internship(internshipId);
            return supervisors.findById(internship.getSupervisorId())
                    .orElseThrow(() -> new IllegalStateException("O professor " + internship.getSupervisorId() + " não existe"));
        });
    }

    private Internship internship(long internshipId) {
        return internships.findById(internshipId)
                .orElseThrow(() -> new IllegalStateException("O estágio " + internshipId + " não existe"));
    }

    private Intern internOf(long internshipId) {
        return read(() -> {
            Internship internship = internship(internshipId);
            return interns.findById(internship.getInternId())
                    .orElseThrow(() -> new IllegalStateException("O estagiário " + internship.getInternId() + " não existe"));
        });
    }

    private <T> T read(Supplier<T> action) {
        return readOnly.execute(status -> action.get());
    }
}
