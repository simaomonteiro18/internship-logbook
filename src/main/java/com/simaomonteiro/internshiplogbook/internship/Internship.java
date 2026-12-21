package com.simaomonteiro.internshiplogbook.internship;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import org.hibernate.annotations.TenantId;

@Entity
@Table(name = "internship")
public class Internship {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private Long tenantId;

    @Column(name = "intern_id", nullable = false)
    private Long internId;

    @Column(name = "supervisor_id", nullable = false)
    private Long supervisorId;

    @Column(name = "tutor_id", nullable = false)
    private Long tutorId;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "required_hours", nullable = false)
    private int requiredHours;

    protected Internship() {
    }

    public Internship(Long internId, Long supervisorId, Long tutorId, Long companyId,
                      LocalDate startDate, LocalDate endDate, int requiredHours) {
        this.internId = internId;
        this.supervisorId = supervisorId;
        this.tutorId = tutorId;
        this.companyId = companyId;
        this.startDate = startDate;
        this.endDate = endDate;
        this.requiredHours = requiredHours;
    }

    public boolean covers(LocalDate date) {
        return !date.isBefore(startDate) && !date.isAfter(endDate);
    }

    public Long getId() {
        return id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public Long getInternId() {
        return internId;
    }

    public Long getSupervisorId() {
        return supervisorId;
    }

    public Long getTutorId() {
        return tutorId;
    }

    public Long getCompanyId() {
        return companyId;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public int getRequiredHours() {
        return requiredHours;
    }
}
