package com.simaomonteiro.internshiplogbook.notebook;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.TenantId;

@Entity
@Table(name = "notebook_reopening")
public class NotebookReopening {

    static final int MAX_REASON_LENGTH = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private Long tenantId;

    @Column(name = "internship_id", nullable = false, updatable = false)
    private Long internshipId;

    @Column(name = "delivery_id", nullable = false, updatable = false)
    private Long deliveryId;

    @Column(name = "reopened_by", nullable = false, updatable = false)
    private Long reopenedBy;

    @Column(name = "reopened_at", nullable = false, updatable = false)
    private Instant reopenedAt;

    @Column(nullable = false, updatable = false)
    private String reason;

    protected NotebookReopening() {
    }

    NotebookReopening(NotebookDelivery delivery, Long supervisorId, String reason, Instant now) {
        this.internshipId = delivery.getInternshipId();
        this.deliveryId = delivery.getId();
        this.reopenedBy = Objects.requireNonNull(supervisorId, "supervisorId");
        this.reason = reason.strip();
        this.reopenedAt = now;
    }

    public Long getId() {
        return id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public Long getInternshipId() {
        return internshipId;
    }

    public Long getDeliveryId() {
        return deliveryId;
    }

    public Long getReopenedBy() {
        return reopenedBy;
    }

    public Instant getReopenedAt() {
        return reopenedAt;
    }

    public String getReason() {
        return reason;
    }
}
