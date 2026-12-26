package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

// as FKs compostas (tenant_id, id) fazem a base de dados recusar ligacoes entre escolas, venham de onde vierem
class CrossSchoolForeignKeysIT extends IntegrationTest {

    static final LocalDate START_DATE = LocalDate.of(2026, 9, 1);
    static final LocalDate END_DATE = LocalDate.of(2026, 12, 18);

    record SchoolData(long school, long intern, long supervisor, long company, long tutor) {
    }

    SchoolData a;
    SchoolData b;

    @BeforeEach
    void data() {
        a = schoolData("A");
        b = schoolData("B");
    }

    @Test
    void internshipWithDataOfItsOwnSchoolIsAccepted() {
        long internship = insertInternship(b.school(), b.intern(), b.supervisor(), b.tutor(), b.company(),
                START_DATE, END_DATE, 300);

        assertThat(internship).isPositive();
    }

    @Test
    void internshipOfSchoolBWithInternOfSchoolAIsRefused() {
        assertThatThrownBy(() -> insertInternship(b.school(), a.intern(), b.supervisor(), b.tutor(), b.company(),
                START_DATE, END_DATE, 300))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_internship_intern");
    }

    @Test
    void internshipOfSchoolBWithSupervisorOfSchoolAIsRefused() {
        assertThatThrownBy(() -> insertInternship(b.school(), b.intern(), a.supervisor(), b.tutor(), b.company(),
                START_DATE, END_DATE, 300))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_internship_supervisor");
    }

    @Test
    void internshipOfSchoolBWithTutorOfSchoolAIsRefused() {
        assertThatThrownBy(() -> insertInternship(b.school(), b.intern(), b.supervisor(), a.tutor(), b.company(),
                START_DATE, END_DATE, 300))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_internship_tutor");
    }

    @Test
    void internshipOfSchoolBWithCompanyOfSchoolAIsRefused() {
        assertThatThrownBy(() -> insertInternship(b.school(), b.intern(), b.supervisor(), b.tutor(), a.company(),
                START_DATE, END_DATE, 300))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_internship_company");
    }

    @Test
    void tutorOfSchoolBInCompanyOfSchoolAIsRefused() {
        assertThatThrownBy(() -> insertTutor(b.school(), a.company(), "Outro Tutor", "outro@empresa-a.pt"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_company_tutor_company");
    }

    @Test
    void hourRegistryValidatedByTutorOfAnotherSchoolIsRefused() {
        long internshipA = insertInternship(a.school(), a.intern(), a.supervisor(), a.tutor(), a.company(),
                START_DATE, END_DATE, 300);

        assertThatThrownBy(() -> insertRegistry(a.school(), internshipA, "APPROVED", b.tutor(), null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_hour_registry_validated_by");
        assertThatThrownBy(() -> insertRegistry(a.school(), internshipA, "REVERSED", a.tutor(), b.tutor()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_hour_registry_reversed_by");

        insertRegistry(a.school(), internshipA, "REVERSED", a.tutor(), a.tutor());
    }

    @Test
    void hourRegistryOfSchoolBForInternshipOfSchoolAIsRefused() {
        long internshipA = insertInternship(a.school(), a.intern(), a.supervisor(), a.tutor(), a.company(),
                START_DATE, END_DATE, 300);

        assertThatThrownBy(() -> insertRegistry(b.school(), internshipA, "DRAFT", null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_hour_registry_internship");
    }

    @Test
    void tutorLinkOfSchoolBForTutorOfSchoolAIsRefused() {
        assertThatThrownBy(() -> insertTutorLink(b.school(), a.tutor()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_tutor_link_tutor");

        assertThat(insertTutorLink(b.school(), b.tutor())).isPositive();
    }

    @Test
    void hourRegistryValidatedViaLinkOfAnotherSchoolIsRefused() {
        long internshipA = insertInternship(a.school(), a.intern(), a.supervisor(), a.tutor(), a.company(),
                START_DATE, END_DATE, 300);
        long linkA = insertTutorLink(a.school(), a.tutor());
        long linkB = insertTutorLink(b.school(), b.tutor());

        assertThatThrownBy(() -> insertValidatedRegistry(a.school(), internshipA, a.tutor(), linkB))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_hour_registry_validated_via_link");

        insertValidatedRegistry(a.school(), internshipA, a.tutor(), linkA);
    }

    @Test
    void weeklyActivityOfSchoolBForInternshipOfSchoolAIsRefused() {
        long internshipA = insertInternship(a.school(), a.intern(), a.supervisor(), a.tutor(), a.company(),
                START_DATE, END_DATE, 300);

        assertThatThrownBy(() -> insertWeeklyActivity(b.school(), internshipA))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_weekly_activity_internship");

        insertWeeklyActivity(a.school(), internshipA);
    }

    @Test
    void finalSectionOfSchoolBForInternshipOfSchoolAIsRefused() {
        long internshipA = insertInternship(a.school(), a.intern(), a.supervisor(), a.tutor(), a.company(),
                START_DATE, END_DATE, 300);

        assertThatThrownBy(() -> insertFinalSection(b.school(), internshipA))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_notebook_final_section_internship");

        insertFinalSection(a.school(), internshipA);
    }

    @Test
    void deliveryOfSchoolBForInternshipOfSchoolAIsRefused() {
        long internshipA = insertInternship(a.school(), a.intern(), a.supervisor(), a.tutor(), a.company(),
                START_DATE, END_DATE, 300);

        assertThatThrownBy(() -> insertDelivery(b.school(), internshipA))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_notebook_delivery_internship");

        assertThat(insertDelivery(a.school(), internshipA)).isPositive();
    }

    @Test
    void reopeningThatPointsToAnotherSchoolIsRefused() {
        long internshipA = insertInternship(a.school(), a.intern(), a.supervisor(), a.tutor(), a.company(),
                START_DATE, END_DATE, 300);
        long internshipB = insertInternship(b.school(), b.intern(), b.supervisor(), b.tutor(), b.company(),
                START_DATE, END_DATE, 300);
        long deliveryA = insertDelivery(a.school(), internshipA);
        long deliveryB = insertDelivery(b.school(), internshipB);

        assertThatThrownBy(() -> insertReopening(b.school(), internshipA, deliveryB, b.supervisor()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_notebook_reopening_internship");
        assertThatThrownBy(() -> insertReopening(b.school(), internshipB, deliveryA, b.supervisor()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_notebook_reopening_delivery");
        assertThatThrownBy(() -> insertReopening(b.school(), internshipB, deliveryB, a.supervisor()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_notebook_reopening_reopened_by");

        insertReopening(b.school(), internshipB, deliveryB, b.supervisor());
    }

    private SchoolData schoolData(String letter) {
        String domain = "escola-" + letter.toLowerCase() + ".pt";
        long school = insertSchool("Escola " + letter);
        long intern = insertIntern(school, "Estagiario " + letter, "estagiario@" + domain, "palavra-passe");
        long supervisor = insertSupervisor(school, "Professor " + letter, "professor@" + domain, "palavra-passe");
        long company = insertCompany(school, "Empresa " + letter);
        long tutor = insertTutor(school, company, "Tutor " + letter, "tutor@empresa-" + letter.toLowerCase() + ".pt");
        return new SchoolData(school, intern, supervisor, company, tutor);
    }

    private void insertRegistry(long tenantId, long internshipId, String status, Long validatedBy, Long reversedBy) {
        jdbcTemplate.update("""
                INSERT INTO hour_registry
                    (tenant_id, internship_id, work_date, start_time, end_time, break_minutes, status,
                     validated_by, reversed_by, created_at, updated_at)
                VALUES (?, ?, DATE '2026-09-11', TIME '09:00', TIME '17:00', 0, ?, ?, ?, now(), now())
                """, tenantId, internshipId, status, validatedBy, reversedBy);
    }

    private void insertWeeklyActivity(long tenantId, long internshipId) {
        jdbcTemplate.update("""
                INSERT INTO weekly_activity
                    (tenant_id, internship_id, week_start, description_html, reflection_html, created_at, updated_at)
                VALUES (?, ?, DATE '2026-09-07', '<p>Texto</p>', '', now(), now())
                """, tenantId, internshipId);
    }

    private void insertFinalSection(long tenantId, long internshipId) {
        jdbcTemplate.update("""
                INSERT INTO notebook_final_section
                    (tenant_id, internship_id, company_description_html, self_assessment_html, created_at, updated_at)
                VALUES (?, ?, '<p>Empresa</p>', '', now(), now())
                """, tenantId, internshipId);
    }

    private long insertDelivery(long tenantId, long internshipId) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO notebook_delivery
                    (tenant_id, internship_id, version, s3_key, sha256, size_bytes, template_version, status, delivered_at)
                VALUES (?, ?, 1, ?, ?, 1000, 'default-v1', 'ENTREGUE', now()) RETURNING id
                """, Long.class, tenantId, internshipId, "chave-" + internshipId, sha256Hex("caderno"));
    }

    private void insertReopening(long tenantId, long internshipId, long deliveryId, long supervisorId) {
        jdbcTemplate.update("""
                INSERT INTO notebook_reopening (tenant_id, internship_id, delivery_id, reopened_by, reopened_at, reason)
                VALUES (?, ?, ?, ?, now(), 'Corrigir a autoavaliação')
                """, tenantId, internshipId, deliveryId, supervisorId);
    }

    private void insertValidatedRegistry(long tenantId, long internshipId, long validatedBy, long viaLinkId) {
        jdbcTemplate.update("""
                INSERT INTO hour_registry
                    (tenant_id, internship_id, work_date, start_time, end_time, break_minutes, status,
                     validated_by, validated_via_link_id, created_at, updated_at)
                VALUES (?, ?, DATE '2026-09-11', TIME '09:00', TIME '17:00', 0, 'APPROVED', ?, ?, now(), now())
                """, tenantId, internshipId, validatedBy, viaLinkId);
    }
}
