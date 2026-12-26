package com.simaomonteiro.internshiplogbook.notebook;

import com.simaomonteiro.internshiplogbook.internship.Internship;
import com.simaomonteiro.internshiplogbook.internship.InternshipRepository;
import com.simaomonteiro.internshiplogbook.outbox.Outbox;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// as duas transacoes da entrega, uma antes e outra depois do upload (decisao 9). Estao numa classe a parte para o
// @Transactional passar pelo proxy: chamadas de dentro do NotebookDeliveryService, nao abriam transacao nenhuma
@Service
public class NotebookDeliveryRecorder {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public record Deliverable(long tenantId, NotebookContent content) {
    }

    private final InternshipRepository internships;
    private final NotebookContentReader reader;
    private final NotebookLock lock;
    private final NotebookDeliveryRepository deliveries;
    private final Outbox outbox;
    private final Clock clock;

    NotebookDeliveryRecorder(InternshipRepository internships, NotebookContentReader reader, NotebookLock lock,
                             NotebookDeliveryRepository deliveries, Outbox outbox, Clock clock) {
        this.internships = internships;
        this.reader = reader;
        this.lock = lock;
        this.deliveries = deliveries;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Deliverable check(long internId, long internshipId) {
        Internship internship = internships.findByIdAndInternId(internshipId, internId)
                .orElseThrow(InternshipNotFoundException::new);
        return new Deliverable(internship.getTenantId(), readDeliverable(internId, internship));
    }

    // a linha do estagio fica bloqueada: de duas entregas em simultaneo, a segunda espera e ja encontra o caderno
    // bloqueado. A linha e os emails ficam na mesma transacao: ou ficam todos, ou nenhum (decisao 5)
    @Transactional
    public NotebookDelivery record(long internId, long internshipId, NotebookContent generated, StoredNotebook file) {
        Internship internship = internships.findWithLockByIdAndInternId(internshipId, internId)
                .orElseThrow(InternshipNotFoundException::new);
        // o tutor pode ter revertido um registo, ou o estagiario mudado o texto, depois de o PDF ser gerado: as
        // condicoes continuavam cumpridas, mas o PDF ja nao era o caderno que fica bloqueado
        if (!readDeliverable(internId, internship).equals(generated)) {
            throw new NotebookChangedException();
        }

        int version = deliveries.findFirstByInternshipIdOrderByVersionDesc(internshipId)
                .map(previous -> {
                    previous.supersede();
                    // sem flush, o INSERT da linha nova saia antes deste UPDATE e batia no indice que so deixa uma
                    // ENTREGUE por estagio
                    deliveries.saveAndFlush(previous);
                    return previous.getVersion() + 1;
                })
                .orElse(1);
        // a base de dados guarda microssegundos; assim a resposta, o email e a listagem mostram o mesmo instante
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        NotebookDelivery delivery = deliveries.saveAndFlush(new NotebookDelivery(internshipId, version, file, now));
        outbox.notebookDelivered(delivery.getTenantId(), delivery.getId(), internshipId, version, now, file.sha256());
        return delivery;
    }

    private NotebookContent readDeliverable(long internId, Internship internship) {
        lock.ensureOpen(internship.getId());
        NotebookContent content = reader.read(internId, internship.getId());
        // o Clock da aplicacao esta na hora de Lisboa, por isso "hoje" e o dia em Lisboa
        if (LocalDate.now(clock).isBefore(internship.getEndDate())) {
            throw new NotebookNotReadyException("O caderno só pode ser entregue a partir do último dia do estágio, "
                    + internship.getEndDate().format(DAY) + ".", content.missing());
        }
        if (!content.missing().nothing()) {
            throw new NotebookNotReadyException("O caderno ainda não pode ser entregue: há coisas em falta.",
                    content.missing());
        }
        return content;
    }
}
