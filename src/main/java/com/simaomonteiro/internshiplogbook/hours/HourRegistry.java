package com.simaomonteiro.internshiplogbook.hours;

import static com.simaomonteiro.internshiplogbook.hours.HourRegistryStatus.APPROVED;
import static com.simaomonteiro.internshiplogbook.hours.HourRegistryStatus.DRAFT;
import static com.simaomonteiro.internshiplogbook.hours.HourRegistryStatus.REJECTED;
import static com.simaomonteiro.internshiplogbook.hours.HourRegistryStatus.REVERSED;
import static com.simaomonteiro.internshiplogbook.hours.HourRegistryStatus.SUBMITTED;

import com.simaomonteiro.internshiplogbook.company.CompanyTutor;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Objects;
import org.hibernate.annotations.TenantId;

@Entity
@Table(name = "hour_registry")
public class HourRegistry {

    static final int MAX_REASON_LENGTH = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private Long tenantId;

    @Column(name = "internship_id", nullable = false, updatable = false)
    private Long internshipId;

    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "break_minutes", nullable = false)
    private int breakMinutes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private HourRegistryStatus status;

    @Column(name = "rejection_reason")
    private String rejectionReason;

    @Column(name = "validated_by")
    private Long validatedBy;

    @Column(name = "validated_via_link_id")
    private Long validatedViaLinkId;

    @Column(name = "validated_at")
    private Instant validatedAt;

    @Column(name = "reversal_reason")
    private String reversalReason;

    @Column(name = "reversed_by")
    private Long reversedBy;

    @Column(name = "reversed_at")
    private Instant reversedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected HourRegistry() {
    }

    public HourRegistry(Long internshipId, HourEntry entry, Instant now) {
        this.internshipId = Objects.requireNonNull(internshipId, "internshipId");
        this.status = DRAFT;
        this.createdAt = now;
        apply(entry, now);
    }

    public void edit(HourEntry entry, Instant now) {
        requireStatus("editar", DRAFT, REJECTED);
        apply(entry, now);
    }

    public void ensureDeletable() {
        requireStatus("apagar", DRAFT);
    }

    public void submit(Instant now) {
        requireStatus("submeter", DRAFT, REJECTED);
        status = SUBMITTED;
        // o motivo da rejeicao so explicava o que havia a corrigir; depois de corrigido deixa de se aplicar
        rejectionReason = null;
        updatedAt = now;
    }

    // o link usado fica gravado: se for revogado por abuso, sabe-se que validacoes vieram dele (decisao 4)
    public void approve(CompanyTutor tutor, long viaLinkId, Instant now) {
        Objects.requireNonNull(tutor, "tutor");
        requireStatus("aprovar", SUBMITTED);
        status = APPROVED;
        validated(tutor, viaLinkId, now);
    }

    public void reject(CompanyTutor tutor, long viaLinkId, String reason, Instant now) {
        Objects.requireNonNull(tutor, "tutor");
        requireStatus("rejeitar", SUBMITTED);
        rejectionReason = requireReason(reason);
        status = REJECTED;
        validated(tutor, viaLinkId, now);
    }

    // validated_by e validated_at ficam intactos: continuam a dizer quem aprovou
    public void reverse(CompanyTutor tutor, String reason, Instant now) {
        Objects.requireNonNull(tutor, "tutor");
        requireStatus("reverter", APPROVED);
        reversalReason = requireReason(reason);
        status = REVERSED;
        reversedBy = tutor.getId();
        reversedAt = now;
        updatedAt = now;
    }

    public HourEntry entry() {
        return new HourEntry(workDate, startTime, endTime, breakMinutes);
    }

    public long workedMinutes() {
        return entry().workedMinutes();
    }

    private void validated(CompanyTutor tutor, long viaLinkId, Instant now) {
        validatedBy = tutor.getId();
        validatedViaLinkId = viaLinkId;
        validatedAt = now;
        updatedAt = now;
    }

    private void apply(HourEntry entry, Instant now) {
        Objects.requireNonNull(entry, "entry");
        workDate = entry.workDate();
        startTime = entry.startTime();
        endTime = entry.endTime();
        breakMinutes = entry.breakMinutes();
        updatedAt = now;
    }

    private void requireStatus(String action, HourRegistryStatus... allowed) {
        if (!Arrays.asList(allowed).contains(status)) {
            throw new HourRegistryStateException(action, status);
        }
    }

    private static String requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new InvalidHourRegistryException("O motivo é obrigatório.");
        }
        String trimmed = reason.strip();
        if (trimmed.length() > MAX_REASON_LENGTH) {
            throw new InvalidHourRegistryException("O motivo não pode ter mais de " + MAX_REASON_LENGTH + " caracteres.");
        }
        return trimmed;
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

    public LocalDate getWorkDate() {
        return workDate;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public int getBreakMinutes() {
        return breakMinutes;
    }

    public HourRegistryStatus getStatus() {
        return status;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public Long getValidatedBy() {
        return validatedBy;
    }

    public Long getValidatedViaLinkId() {
        return validatedViaLinkId;
    }

    public Instant getValidatedAt() {
        return validatedAt;
    }

    public String getReversalReason() {
        return reversalReason;
    }

    public Long getReversedBy() {
        return reversedBy;
    }

    public Instant getReversedAt() {
        return reversedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
