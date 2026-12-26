package com.simaomonteiro.internshiplogbook.notebook;

import com.simaomonteiro.internshiplogbook.internship.Internship;
import com.simaomonteiro.internshiplogbook.internship.InternshipRepository;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// a entrega reaberta continua ENTREGUE ate a entrega seguinte a substituir: ate la, e ela a versao em vigor (decisao 7)
@Service
public class NotebookReopeningService {

    private final InternshipRepository internships;
    private final NotebookDeliveryRepository deliveries;
    private final NotebookReopeningRepository reopenings;
    private final Clock clock;

    NotebookReopeningService(InternshipRepository internships, NotebookDeliveryRepository deliveries,
                             NotebookReopeningRepository reopenings, Clock clock) {
        this.internships = internships;
        this.deliveries = deliveries;
        this.reopenings = reopenings;
        this.clock = clock;
    }

    @Transactional
    public void reopen(long supervisorId, long internshipId, String reason) {
        Internship internship = internships.findWithLockByIdAndSupervisorId(internshipId, supervisorId)
                .orElseThrow(InternshipNotFoundException::new);
        NotebookDelivery delivery = deliveries.findLocking(internship.getId())
                .orElseThrow(NotebookNotDeliveredException::new);
        reopenings.save(new NotebookReopening(delivery, supervisorId, reason, clock.instant()));
    }
}
