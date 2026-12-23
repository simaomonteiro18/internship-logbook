package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.simaomonteiro.internshiplogbook.hours.HourEntry;
import com.simaomonteiro.internshiplogbook.hours.HourRegistry;
import com.simaomonteiro.internshiplogbook.hours.HourRegistryService;
import com.simaomonteiro.internshiplogbook.hours.HourRegistryStatus;
import com.simaomonteiro.internshiplogbook.hours.InvalidHourRegistryException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// as transicoes do tutor testadas pelo servico; pela API estao no TutorApiIT
class HourRegistryServiceIT extends IntegrationTest {

    static final LocalDate MONDAY = LocalDate.of(2026, 9, 14);

    @Autowired
    HourRegistryService service;

    long school;
    long internId;
    long tutorId;
    long otherTutorId;
    long linkId;
    long otherLinkId;
    long internshipId;

    @BeforeEach
    void data() {
        school = insertSchool("Escola A");
        internId = insertIntern(school, "Ana Silva", "ana@escola-a.pt", "palavra-passe-da-ana");
        long supervisorId = insertSupervisor(school, "Carla Sousa", "carla@escola-a.pt", "palavra-passe-da-carla");
        long company = insertCompany(school, "Oficina Lda");
        tutorId = insertTutor(school, company, "Rita Gomes", "rita@oficina.pt");
        otherTutorId = insertTutor(school, company, "Paulo Dias", "paulo@oficina.pt");
        linkId = insertTutorLink(school, tutorId);
        otherLinkId = insertTutorLink(school, otherTutorId);
        internshipId = insertInternship(school, internId, supervisorId, tutorId, company,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 300);
    }

    @Test
    void rejectedCorrectedApprovedAndReversedKeepsApproverAndOnlyReversalReason() {
        long id = create(MONDAY, LocalTime.of(9, 0), LocalTime.of(19, 0), 0).getId();
        asTenant(school, () -> service.submit(internId, internshipId, id));
        asTenant(school, () -> service.reject(tutorId, linkId, id, "Faltou a pausa de almoço."));

        asTenant(school, () -> service.edit(internId, internshipId, id,
                new HourEntry(MONDAY, LocalTime.of(9, 0), LocalTime.of(19, 0), 60)));
        asTenant(school, () -> service.submit(internId, internshipId, id));
        CLOCK.advance(Duration.ofHours(1));
        Instant approvedAt = CLOCK.instant();
        asTenant(school, () -> service.approve(tutorId, linkId, id));
        CLOCK.advance(Duration.ofDays(2));
        Instant reversedAt = CLOCK.instant();
        asTenant(school, () -> service.reverse(tutorId, id, "As horas eram de terça-feira."));

        Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM hour_registry WHERE id = ?", id);
        assertThat(row.get("status")).isEqualTo("REVERSED");
        assertThat(row.get("rejection_reason")).isNull();
        assertThat(row.get("reversal_reason")).isEqualTo("As horas eram de terça-feira.");
        assertThat(row.get("reversed_by")).isEqualTo(tutorId);
        assertThat(instant(row.get("reversed_at"))).isEqualTo(reversedAt);
        assertThat(row.get("validated_by")).isEqualTo(tutorId);
        assertThat(instant(row.get("validated_at"))).isEqualTo(approvedAt);
    }

    @Test
    void totalOnlyCountsApprovedAndReplacementEntersWhenApproved() {
        long first = create(MONDAY, LocalTime.of(9, 0), LocalTime.of(17, 0), 60).getId();
        asTenant(school, () -> service.submit(internId, internshipId, first));
        assertThat(approvedMinutes()).isZero();

        asTenant(school, () -> service.approve(tutorId, linkId, first));
        assertThat(approvedMinutes()).isEqualTo(420);

        asTenant(school, () -> service.reverse(tutorId, first, "Estava de férias."));
        assertThat(approvedMinutes()).isZero();

        long replacement = create(MONDAY, LocalTime.of(9, 0), LocalTime.of(13, 0), 0).getId();
        asTenant(school, () -> service.submit(internId, internshipId, replacement));
        assertThat(approvedMinutes()).isZero();

        asTenant(school, () -> service.approve(tutorId, linkId, replacement));
        assertThat(approvedMinutes()).isEqualTo(240);
    }

    @Test
    void draftSubmittedAndRejectedDoNotCount() {
        create(MONDAY.minusDays(3), LocalTime.of(9, 0), LocalTime.of(17, 0), 0);
        long submitted = create(MONDAY.minusDays(2), LocalTime.of(9, 0), LocalTime.of(17, 0), 0).getId();
        long rejected = create(MONDAY.minusDays(1), LocalTime.of(9, 0), LocalTime.of(17, 0), 0).getId();
        asTenant(school, () -> service.submit(internId, internshipId, submitted));
        asTenant(school, () -> service.submit(internId, internshipId, rejected));
        asTenant(school, () -> service.reject(tutorId, linkId, rejected, "Não esteve cá."));

        assertThat(approvedMinutes()).isZero();
        assertThat(asTenant(school, () -> service.summary(internId, internshipId)).requiredHours()).isEqualTo(300);
    }

    @Test
    void rejectOrReverseWithoutReasonIsRefusedAndNothingChanges() {
        long id = create(MONDAY, LocalTime.of(9, 0), LocalTime.of(17, 0), 0).getId();
        asTenant(school, () -> service.submit(internId, internshipId, id));

        assertThatThrownBy(() -> asTenant(school, () -> service.reject(tutorId, linkId, id, " ")))
                .isInstanceOf(InvalidHourRegistryException.class);
        assertThat(status(id)).isEqualTo("SUBMITTED");

        asTenant(school, () -> service.approve(tutorId, linkId, id));
        assertThatThrownBy(() -> asTenant(school, () -> service.reverse(tutorId, id, null)))
                .isInstanceOf(InvalidHourRegistryException.class);
        assertThat(status(id)).isEqualTo("APPROVED");
    }

    @Test
    void tutorOfAnotherInternshipCannotValidate() {
        long id = create(MONDAY, LocalTime.of(9, 0), LocalTime.of(17, 0), 0).getId();
        asTenant(school, () -> service.submit(internId, internshipId, id));

        assertThatThrownBy(() -> asTenant(school, () -> service.approve(otherTutorId, otherLinkId, id)))
                .hasMessage("Estágio ou registo de horas não encontrado.");
        assertThat(status(id)).isEqualTo("SUBMITTED");
    }

    @Test
    void tutorTransitionInAnotherSchoolDoesNotFindTheRegistry() {
        long otherSchool = insertSchool("Escola B");
        long id = create(MONDAY, LocalTime.of(9, 0), LocalTime.of(17, 0), 0).getId();
        asTenant(school, () -> service.submit(internId, internshipId, id));

        assertThatThrownBy(() -> asTenant(otherSchool, () -> service.approve(tutorId, linkId, id)))
                .hasMessage("Estágio ou registo de horas não encontrado.");
        assertThat(status(id)).isEqualTo("SUBMITTED");
    }

    @Test
    void approveRecordsTutorAndClockTime() {
        long id = create(MONDAY, LocalTime.of(9, 0), LocalTime.of(17, 0), 0).getId();
        asTenant(school, () -> service.submit(internId, internshipId, id));

        HourRegistry approved = asTenant(school, () -> service.approve(tutorId, linkId, id));

        assertThat(approved.getStatus()).isEqualTo(HourRegistryStatus.APPROVED);
        assertThat(approved.getValidatedBy()).isEqualTo(tutorId);
        assertThat(approved.getValidatedViaLinkId()).isEqualTo(linkId);
        assertThat(approved.getValidatedAt()).isEqualTo(START);
    }

    private HourRegistry create(LocalDate date, LocalTime start, LocalTime end, int breakMinutes) {
        return asTenant(school, () -> service.create(internId, internshipId, new HourEntry(date, start, end, breakMinutes)));
    }

    private long approvedMinutes() {
        return asTenant(school, () -> service.summary(internId, internshipId)).approvedMinutes();
    }

    private String status(long id) {
        return jdbcTemplate.queryForObject("SELECT status FROM hour_registry WHERE id = ?", String.class, id);
    }

    private static Instant instant(Object timestamp) {
        return switch (timestamp) {
            case OffsetDateTime offset -> offset.toInstant();
            case Timestamp sql -> sql.toInstant();
            default -> throw new IllegalArgumentException(String.valueOf(timestamp));
        };
    }
}
