package com.simaomonteiro.internshiplogbook.notebook;

import com.simaomonteiro.internshiplogbook.internship.Internship;
import com.simaomonteiro.internshiplogbook.internship.InternshipRepository;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// sem filtro por escola aqui: o @TenantId restringe todas as consultas a escola da sessao
@Service
public class WeeklyActivityService {

    private final WeeklyActivityRepository activities;
    private final InternshipRepository internships;
    private final NotebookLock lock;
    private final HtmlSanitizer sanitizer;
    private final Clock clock;

    WeeklyActivityService(WeeklyActivityRepository activities, InternshipRepository internships,
                          NotebookLock lock, HtmlSanitizer sanitizer, Clock clock) {
        this.activities = activities;
        this.internships = internships;
        this.lock = lock;
        this.sanitizer = sanitizer;
        this.clock = clock;
    }

    // PUT idempotente: a semana e identificada pela segunda-feira, e um segundo pedido igual atualiza a mesma linha
    @Transactional
    public WeeklyActivity save(long internId, long internshipId, LocalDate weekStart,
                               String descriptionHtml, String reflectionHtml) {
        Internship internship = internships.findWithLockByIdAndInternId(internshipId, internId)
                .orElseThrow(InternshipNotFoundException::new);
        lock.ensureOpen(internship.getId());
        validateWeek(internship, weekStart);
        Instant now = clock.instant();
        WeeklyActivity activity = activities.findByInternshipIdAndWeekStart(internship.getId(), weekStart)
                .orElseGet(() -> new WeeklyActivity(internship.getId(), weekStart, now));
        activity.write(sanitizer.sanitize(descriptionHtml), sanitizer.sanitize(reflectionHtml), now);
        return activities.save(activity);
    }

    @Transactional(readOnly = true)
    public List<WeeklyActivity> list(long internId, long internshipId) {
        Internship internship = internships.findByIdAndInternId(internshipId, internId)
                .orElseThrow(InternshipNotFoundException::new);
        return activities.findByInternshipIdOrderByWeekStartAsc(internship.getId());
    }

    private void validateWeek(Internship internship, LocalDate weekStart) {
        if (weekStart.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw new InvalidWeekException("A semana tem de começar a uma segunda-feira.");
        }
        LocalDate weekEnd = weekStart.plusDays(6);
        if (weekEnd.isBefore(internship.getStartDate()) || weekStart.isAfter(internship.getEndDate())) {
            throw new InvalidWeekException("A semana tem de ter pelo menos um dia dentro do período do estágio, de "
                    + internship.getStartDate() + " a " + internship.getEndDate() + ".");
        }
        // o Clock da aplicacao esta na hora de Lisboa, por isso "hoje" e o dia em Lisboa
        if (weekStart.isAfter(LocalDate.now(clock))) {
            throw new InvalidWeekException("A semana não pode começar no futuro.");
        }
    }
}
