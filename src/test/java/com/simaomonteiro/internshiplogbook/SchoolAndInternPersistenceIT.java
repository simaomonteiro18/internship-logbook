package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.simaomonteiro.internshiplogbook.intern.Intern;
import com.simaomonteiro.internshiplogbook.intern.InternRepository;
import com.simaomonteiro.internshiplogbook.school.SchoolRepository;
import com.simaomonteiro.internshiplogbook.tenant.MissingTenantException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

class SchoolAndInternPersistenceIT extends IntegrationTest {

    @Autowired
    SchoolRepository schoolRepository;

    @Autowired
    InternRepository internRepository;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Test
    void migrationsAreApplied() {
        Integer applied = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE version IN ('1', '2') AND success", Integer.class);

        assertThat(applied).isEqualTo(2);
    }

    @Test
    void savesAndReadsSchoolAndIntern() {
        long schoolId = insertSchool("Escola Secundaria de Teste");

        Intern intern = asTenant(schoolId, () -> internRepository.save(new Intern("Ana Silva", "ana@example.com", "hash")));

        asTenant(schoolId, () -> transactionTemplate.execute(status -> {
            Intern savedIntern = internRepository.findById(intern.getId()).orElseThrow();

            assertThat(schoolRepository.findById(schoolId).orElseThrow().getName())
                    .isEqualTo("Escola Secundaria de Teste");
            assertThat(savedIntern.getTenantId()).isEqualTo(schoolId);
            assertThat(savedIntern.getSchool().getName()).isEqualTo("Escola Secundaria de Teste");
            assertThat(savedIntern.getName()).isEqualTo("Ana Silva");
            assertThat(savedIntern.getEmail()).isEqualTo("ana@example.com");
            assertThat(savedIntern.getPasswordHash()).isEqualTo("hash");
            return null;
        }));
    }

    @Test
    void savesInternWithTenantFromSession() {
        long schoolId = insertSchool("Escola A");

        Intern intern = asTenant(schoolId, () -> internRepository.save(new Intern("Ana Silva", "ana@example.com", "hash")));

        Long tenantId = jdbcTemplate.queryForObject("SELECT tenant_id FROM intern WHERE id = ?", Long.class, intern.getId());
        assertThat(tenantId).isEqualTo(schoolId);
    }

    @Test
    void rejectsInternWithUnknownTenant() {
        assertThatThrownBy(() -> asTenant(-1L, () -> internRepository.saveAndFlush(
                new Intern("Ana Silva", "ana@example.com", "hash"))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsDuplicateInternEmail() {
        long schoolA = insertSchool("Escola A");
        long schoolB = insertSchool("Escola B");
        insertIntern(schoolA, "Ana Silva", "ana@example.com", "segredo");

        assertThatThrownBy(() -> insertIntern(schoolB, "Outra Ana", "ana@example.com", "segredo"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsInternEmailWithUppercase() {
        long schoolId = insertSchool("Escola A");

        assertThatThrownBy(() -> insertIntern(schoolId, "Ana Silva", "Ana@escola.pt", "segredo"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_intern_email_lowercase");
    }

    @Test
    void rejectsSupervisorEmailWithUppercase() {
        long schoolId = insertSchool("Escola A");

        assertThatThrownBy(() -> insertSupervisor(schoolId, "Carla Sousa", "Carla@escola.pt", "segredo"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_school_supervisor_email_lowercase");
    }

    @Test
    void readingInternWithoutTenantFails() {
        long schoolId = insertSchool("Escola A");
        long internId = insertIntern(schoolId, "Ana Silva", "ana@example.com", "segredo");

        assertThatThrownBy(() -> internRepository.findById(internId))
                .hasRootCauseInstanceOf(MissingTenantException.class);
    }

    @Test
    void doesNotReadInternOfAnotherSchool() {
        long schoolA = insertSchool("Escola A");
        long schoolB = insertSchool("Escola B");
        long internOfB = insertIntern(schoolB, "Bruno Costa", "bruno@example.com", "segredo");

        assertThat(asTenant(schoolA, () -> internRepository.findById(internOfB))).isEmpty();
        assertThat(asTenant(schoolB, () -> internRepository.findById(internOfB))).isPresent();
    }
}
