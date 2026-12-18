package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.simaomonteiro.internshiplogbook.intern.Intern;
import com.simaomonteiro.internshiplogbook.intern.InternRepository;
import com.simaomonteiro.internshiplogbook.school.School;
import com.simaomonteiro.internshiplogbook.school.SchoolRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest
@Transactional
class SchoolAndInternPersistenceIT {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    EntityManager entityManager;

    @Autowired
    SchoolRepository schoolRepository;

    @Autowired
    InternRepository internRepository;

    @Test
    void migrationsAreApplied() {
        Integer applied = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE version = '1' AND success", Integer.class);

        assertThat(applied).isEqualTo(1);
    }

    @Test
    void savesAndReadsSchoolAndIntern() {
        School school = schoolRepository.save(new School("Escola Secundaria de Teste"));
        Intern intern = internRepository.save(
                new Intern(school.getId(), "Ana Silva", "ana@example.com", "hash"));

        // sem isto o find devolvia as instancias em cache em vez de ler da base de dados
        entityManager.flush();
        entityManager.clear();

        School savedSchool = schoolRepository.findById(school.getId()).orElseThrow();
        Intern savedIntern = internRepository.findById(intern.getId()).orElseThrow();

        assertThat(savedSchool.getName()).isEqualTo("Escola Secundaria de Teste");
        assertThat(savedIntern.getTenantId()).isEqualTo(school.getId());
        assertThat(savedIntern.getSchool().getName()).isEqualTo("Escola Secundaria de Teste");
        assertThat(savedIntern.getName()).isEqualTo("Ana Silva");
        assertThat(savedIntern.getEmail()).isEqualTo("ana@example.com");
        assertThat(savedIntern.getPasswordHash()).isEqualTo("hash");
    }

    @Test
    void rejectsInternWithUnknownTenant() {
        assertThatThrownBy(() -> internRepository.saveAndFlush(
                new Intern(-1L, "Ana Silva", "ana@example.com", "hash")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
