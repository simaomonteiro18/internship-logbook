package com.simaomonteiro.internshiplogbook.notebook;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface NotebookDeliveryRepository extends JpaRepository<NotebookDelivery, Long> {

    List<NotebookDelivery> findByInternshipIdOrderByVersionAsc(Long internshipId);

    Optional<NotebookDelivery> findByInternshipIdAndVersion(Long internshipId, int version);

    Optional<NotebookDelivery> findFirstByInternshipIdOrderByVersionDesc(Long internshipId);

    // a entrega que bloqueia o caderno: a que esta em vigor e que o professor ainda nao reabriu (decisao 7)
    @Query("""
            SELECT d FROM NotebookDelivery d
            WHERE d.internshipId = :internshipId AND d.status = ENTREGUE
              AND NOT EXISTS (SELECT r.id FROM NotebookReopening r WHERE r.deliveryId = d.id)
            """)
    Optional<NotebookDelivery> findLocking(Long internshipId);
}
