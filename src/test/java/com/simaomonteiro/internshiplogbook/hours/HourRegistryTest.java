package com.simaomonteiro.internshiplogbook.hours;

import static com.simaomonteiro.internshiplogbook.hours.HourRegistryStatus.APPROVED;
import static com.simaomonteiro.internshiplogbook.hours.HourRegistryStatus.DRAFT;
import static com.simaomonteiro.internshiplogbook.hours.HourRegistryStatus.REJECTED;
import static com.simaomonteiro.internshiplogbook.hours.HourRegistryStatus.REVERSED;
import static com.simaomonteiro.internshiplogbook.hours.HourRegistryStatus.SUBMITTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.simaomonteiro.internshiplogbook.company.CompanyTutor;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class HourRegistryTest {

    static final Instant NOW = Instant.parse("2026-09-14T09:00:00Z");
    static final CompanyTutor TUTOR = new CompanyTutor(1L, "Rita Gomes", "rita@empresa.pt");
    static final long LINK_ID = 7L;
    static final HourEntry ENTRY = entry(LocalTime.of(9, 0), LocalTime.of(17, 0), 60);
    static final HourEntry OTHER_ENTRY = entry(LocalTime.of(10, 0), LocalTime.of(14, 0), 0);

    enum Action { SUBMIT, APPROVE, REJECT, REVERSE, EDIT, DELETE }

    // a maquina de estados da decisao 3; tudo o que nao esta aqui e proibido
    static final Map<Action, Set<HourRegistryStatus>> ALLOWED = Map.of(
            Action.SUBMIT, Set.of(DRAFT, REJECTED),
            Action.APPROVE, Set.of(SUBMITTED),
            Action.REJECT, Set.of(SUBMITTED),
            Action.REVERSE, Set.of(APPROVED),
            Action.EDIT, Set.of(DRAFT, REJECTED),
            Action.DELETE, Set.of(DRAFT));

    static Stream<Arguments> everyActionInEveryStatus() {
        return Arrays.stream(Action.values())
                .flatMap(action -> Arrays.stream(HourRegistryStatus.values()).map(status -> Arguments.of(action, status)));
    }

    @ParameterizedTest(name = "{0} em {1}")
    @MethodSource("everyActionInEveryStatus")
    void allowedTransitionsWorkAndForbiddenOnesThrow(Action action, HourRegistryStatus from) {
        HourRegistry registry = inStatus(from);

        if (ALLOWED.get(action).contains(from)) {
            assertThatCode(() -> perform(action, registry)).doesNotThrowAnyException();
            assertThat(registry.getStatus()).isEqualTo(statusAfter(action, from));
        } else {
            assertThatThrownBy(() -> perform(action, registry))
                    .isInstanceOf(HourRegistryStateException.class)
                    .hasMessageContaining(from.name());
            assertThat(registry.getStatus()).isEqualTo(from);
            assertThat(registry.entry()).isEqualTo(ENTRY);
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void rejectWithoutReasonIsRefused(String reason) {
        HourRegistry registry = inStatus(SUBMITTED);

        assertThatThrownBy(() -> registry.reject(TUTOR, LINK_ID, reason, NOW))
                .isInstanceOf(InvalidHourRegistryException.class)
                .hasMessage("O motivo é obrigatório.");
        assertThat(registry.getStatus()).isEqualTo(SUBMITTED);
        assertThat(registry.getRejectionReason()).isNull();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void reverseWithoutReasonIsRefused(String reason) {
        HourRegistry registry = inStatus(APPROVED);

        assertThatThrownBy(() -> registry.reverse(TUTOR, reason, NOW))
                .isInstanceOf(InvalidHourRegistryException.class)
                .hasMessage("O motivo é obrigatório.");
        assertThat(registry.getStatus()).isEqualTo(APPROVED);
        assertThat(registry.getReversalReason()).isNull();
        assertThat(registry.getReversedAt()).isNull();
    }

    @Test
    void editChangesDateHoursAndBreak() {
        HourRegistry registry = new HourRegistry(1L, ENTRY, NOW);

        registry.edit(OTHER_ENTRY, NOW.plusSeconds(60));

        assertThat(registry.entry()).isEqualTo(OTHER_ENTRY);
        assertThat(registry.workedMinutes()).isEqualTo(240);
        assertThat(registry.getUpdatedAt()).isEqualTo(NOW.plusSeconds(60));
        assertThat(registry.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void resubmittingClearsRejectionReason() {
        HourRegistry registry = inStatus(SUBMITTED);
        registry.reject(TUTOR, LINK_ID, "  Faltou a pausa de almoço.  ", NOW);
        assertThat(registry.getRejectionReason()).isEqualTo("Faltou a pausa de almoço.");

        registry.edit(OTHER_ENTRY, NOW);
        registry.submit(NOW);

        assertThat(registry.getRejectionReason()).isNull();
    }

    @Test
    void reverseKeepsWhoApprovedAndWhen() {
        HourRegistry registry = inStatus(SUBMITTED);
        registry.approve(TUTOR, LINK_ID, NOW);

        registry.reverse(TUTOR, "Horas trocadas com o dia seguinte.", NOW.plusSeconds(3600));

        assertThat(registry.getValidatedAt()).isEqualTo(NOW);
        assertThat(registry.getValidatedViaLinkId()).isEqualTo(LINK_ID);
        assertThat(registry.getReversedAt()).isEqualTo(NOW.plusSeconds(3600));
        assertThat(registry.getReversalReason()).isEqualTo("Horas trocadas com o dia seguinte.");
    }

    @Test
    void reasonLongerThanColumnIsRefused() {
        HourRegistry registry = inStatus(SUBMITTED);

        assertThatThrownBy(() -> registry.reject(TUTOR, LINK_ID, "x".repeat(1001), NOW))
                .isInstanceOf(InvalidHourRegistryException.class);
    }

    @Test
    void entryRefusesEndBeforeOrAtStart() {
        assertThatThrownBy(() -> entry(LocalTime.of(17, 0), LocalTime.of(9, 0), 0))
                .isInstanceOf(InvalidHourRegistryException.class);
        assertThatThrownBy(() -> entry(LocalTime.of(9, 0), LocalTime.of(9, 0), 0))
                .isInstanceOf(InvalidHourRegistryException.class);
    }

    @Test
    void entryRefusesBreakEqualToOrLongerThanShiftAndNegativeBreak() {
        assertThatThrownBy(() -> entry(LocalTime.of(9, 0), LocalTime.of(10, 0), 60))
                .isInstanceOf(InvalidHourRegistryException.class);
        assertThatThrownBy(() -> entry(LocalTime.of(9, 0), LocalTime.of(10, 0), 90))
                .isInstanceOf(InvalidHourRegistryException.class);
        assertThatThrownBy(() -> entry(LocalTime.of(9, 0), LocalTime.of(10, 0), -1))
                .isInstanceOf(InvalidHourRegistryException.class);
    }

    @Test
    void entryAcceptsLongDayBecauseThereIsNoDailyLimit() {
        HourEntry fourteenHours = entry(LocalTime.of(7, 0), LocalTime.of(21, 0), 0);

        assertThat(fourteenHours.workedMinutes()).isEqualTo(14 * 60);
    }

    private static HourEntry entry(LocalTime start, LocalTime end, int breakMinutes) {
        return new HourEntry(LocalDate.of(2026, 9, 14), start, end, breakMinutes);
    }

    private static HourRegistry inStatus(HourRegistryStatus status) {
        HourRegistry registry = new HourRegistry(1L, ENTRY, NOW);
        switch (status) {
            case DRAFT -> {
            }
            case SUBMITTED -> registry.submit(NOW);
            case APPROVED -> {
                registry.submit(NOW);
                registry.approve(TUTOR, LINK_ID, NOW);
            }
            case REJECTED -> {
                registry.submit(NOW);
                registry.reject(TUTOR, LINK_ID, "Horas a mais.", NOW);
            }
            case REVERSED -> {
                registry.submit(NOW);
                registry.approve(TUTOR, LINK_ID, NOW);
                registry.reverse(TUTOR, "Dia errado.", NOW);
            }
        }
        assertThat(registry.getStatus()).isEqualTo(status);
        return registry;
    }

    private static void perform(Action action, HourRegistry registry) {
        switch (action) {
            case SUBMIT -> registry.submit(NOW);
            case APPROVE -> registry.approve(TUTOR, LINK_ID, NOW);
            case REJECT -> registry.reject(TUTOR, LINK_ID, "Horas a mais.", NOW);
            case REVERSE -> registry.reverse(TUTOR, "Dia errado.", NOW);
            case EDIT -> registry.edit(OTHER_ENTRY, NOW);
            case DELETE -> registry.ensureDeletable();
        }
    }

    private static HourRegistryStatus statusAfter(Action action, HourRegistryStatus from) {
        return switch (action) {
            case SUBMIT -> SUBMITTED;
            case APPROVE -> APPROVED;
            case REJECT -> REJECTED;
            case REVERSE -> REVERSED;
            case EDIT, DELETE -> from;
        };
    }
}
