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
@Table(name = "notebook_final_section")
public class NotebookFinalSection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private Long tenantId;

    @Column(name = "internship_id", nullable = false, updatable = false)
    private Long internshipId;

    @Column(name = "company_description_html", nullable = false)
    private String companyDescriptionHtml;

    @Column(name = "self_assessment_html", nullable = false)
    private String selfAssessmentHtml;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected NotebookFinalSection() {
    }

    NotebookFinalSection(Long internshipId, Instant now) {
        this.internshipId = Objects.requireNonNull(internshipId, "internshipId");
        this.createdAt = now;
    }

    // recebe o texto ja sanitizado pelo HtmlSanitizer
    void write(String companyDescriptionHtml, String selfAssessmentHtml, Instant now) {
        this.companyDescriptionHtml = Objects.requireNonNull(companyDescriptionHtml, "companyDescriptionHtml");
        this.selfAssessmentHtml = Objects.requireNonNull(selfAssessmentHtml, "selfAssessmentHtml");
        this.updatedAt = now;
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

    public String getCompanyDescriptionHtml() {
        return companyDescriptionHtml;
    }

    public String getSelfAssessmentHtml() {
        return selfAssessmentHtml;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
