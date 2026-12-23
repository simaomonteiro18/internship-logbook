package com.simaomonteiro.internshiplogbook.notebook;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import org.hibernate.annotations.TenantId;

// sem estados: o texto edita-se ate a entrega e so e avaliado no fim (decisao 10)
@Entity
@Table(name = "weekly_activity")
public class WeeklyActivity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private Long tenantId;

    @Column(name = "internship_id", nullable = false, updatable = false)
    private Long internshipId;

    @Column(name = "week_start", nullable = false, updatable = false)
    private LocalDate weekStart;

    @Column(name = "description_html", nullable = false)
    private String descriptionHtml;

    @Column(name = "reflection_html", nullable = false)
    private String reflectionHtml;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected WeeklyActivity() {
    }

    WeeklyActivity(Long internshipId, LocalDate weekStart, Instant now) {
        this.internshipId = Objects.requireNonNull(internshipId, "internshipId");
        this.weekStart = Objects.requireNonNull(weekStart, "weekStart");
        this.createdAt = now;
    }

    // recebe o texto ja sanitizado pelo HtmlSanitizer
    void write(String descriptionHtml, String reflectionHtml, Instant now) {
        this.descriptionHtml = Objects.requireNonNull(descriptionHtml, "descriptionHtml");
        this.reflectionHtml = Objects.requireNonNull(reflectionHtml, "reflectionHtml");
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

    public LocalDate getWeekStart() {
        return weekStart;
    }

    public String getDescriptionHtml() {
        return descriptionHtml;
    }

    public String getReflectionHtml() {
        return reflectionHtml;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
