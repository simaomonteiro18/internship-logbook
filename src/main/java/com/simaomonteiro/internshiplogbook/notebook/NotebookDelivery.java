package com.simaomonteiro.internshiplogbook.notebook;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.TenantId;

// uma versao entregue do caderno. So o estado muda: o ficheiro, o hash e a data ficam para sempre (decisao 7)
@Entity
@Table(name = "notebook_delivery")
public class NotebookDelivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private Long tenantId;

    @Column(name = "internship_id", nullable = false, updatable = false)
    private Long internshipId;

    @Column(nullable = false, updatable = false)
    private int version;

    @Column(name = "s3_key", nullable = false, updatable = false)
    private String s3Key;

    @Column(nullable = false, updatable = false)
    private String sha256;

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private long sizeBytes;

    @Column(name = "template_version", nullable = false, updatable = false)
    private String templateVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotebookDeliveryStatus status;

    @Column(name = "delivered_at", nullable = false, updatable = false)
    private Instant deliveredAt;

    protected NotebookDelivery() {
    }

    NotebookDelivery(Long internshipId, int version, StoredNotebook file, Instant now) {
        this.internshipId = Objects.requireNonNull(internshipId, "internshipId");
        this.version = version;
        this.s3Key = file.key();
        this.sha256 = file.sha256();
        this.sizeBytes = file.sizeBytes();
        this.templateVersion = file.templateVersion();
        this.status = NotebookDeliveryStatus.ENTREGUE;
        this.deliveredAt = now;
    }

    void supersede() {
        if (status != NotebookDeliveryStatus.ENTREGUE) {
            throw new IllegalStateException("Uma entrega no estado " + status + " não pode ser substituída");
        }
        status = NotebookDeliveryStatus.SUBSTITUIDO;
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

    public int getVersion() {
        return version;
    }

    public String getS3Key() {
        return s3Key;
    }

    public String getSha256() {
        return sha256;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getTemplateVersion() {
        return templateVersion;
    }

    public NotebookDeliveryStatus getStatus() {
        return status;
    }

    public Instant getDeliveredAt() {
        return deliveredAt;
    }
}
