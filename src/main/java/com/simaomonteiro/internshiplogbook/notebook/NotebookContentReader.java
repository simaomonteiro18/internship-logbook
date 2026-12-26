package com.simaomonteiro.internshiplogbook.notebook;

import com.simaomonteiro.internshiplogbook.company.CompanyRepository;
import com.simaomonteiro.internshiplogbook.company.CompanyTutorRepository;
import com.simaomonteiro.internshiplogbook.hours.HourRegistry;
import com.simaomonteiro.internshiplogbook.hours.HourRegistryRepository;
import com.simaomonteiro.internshiplogbook.hours.HourRegistryStatus;
import com.simaomonteiro.internshiplogbook.intern.Intern;
import com.simaomonteiro.internshiplogbook.intern.InternRepository;
import com.simaomonteiro.internshiplogbook.internship.Internship;
import com.simaomonteiro.internshiplogbook.internship.InternshipRepository;
import com.simaomonteiro.internshiplogbook.notebook.NotebookContent.ApprovedDay;
import com.simaomonteiro.internshiplogbook.notebook.NotebookContent.Missing;
import com.simaomonteiro.internshiplogbook.notebook.NotebookContent.Week;
import com.simaomonteiro.internshiplogbook.supervisor.SchoolSupervisorRepository;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// sem filtro por escola aqui: o @TenantId restringe todas as consultas a escola da sessao
@Service
public class NotebookContentReader {

    private final InternshipRepository internships;
    private final InternRepository interns;
    private final CompanyRepository companies;
    private final CompanyTutorRepository tutors;
    private final SchoolSupervisorRepository supervisors;
    private final HourRegistryRepository registries;
    private final WeeklyActivityRepository activities;
    private final NotebookFinalSectionRepository sections;
    private final HtmlSanitizer sanitizer;
    private final Clock clock;

    NotebookContentReader(InternshipRepository internships, InternRepository interns, CompanyRepository companies,
                          CompanyTutorRepository tutors, SchoolSupervisorRepository supervisors,
                          HourRegistryRepository registries, WeeklyActivityRepository activities,
                          NotebookFinalSectionRepository sections, HtmlSanitizer sanitizer, Clock clock) {
        this.internships = internships;
        this.interns = interns;
        this.companies = companies;
        this.tutors = tutors;
        this.supervisors = supervisors;
        this.registries = registries;
        this.activities = activities;
        this.sections = sections;
        this.sanitizer = sanitizer;
        this.clock = clock;
    }

    // devolve so valores, nunca entidades: quando este metodo acaba, a transacao fecha e a ligacao volta ao pool
    @Transactional(readOnly = true)
    public NotebookContent read(long internId, long internshipId) {
        Internship internship = internships.findByIdAndInternId(internshipId, internId)
                .orElseThrow(InternshipNotFoundException::new);
        Intern intern = interns.findById(internId).orElseThrow();
        // um registo REVERSED nao aparece no caderno nem no que falta
        List<HourRegistry> valid = registries.findByInternshipIdAndStatusNotOrderByWorkDateAscIdAsc(
                internship.getId(), HourRegistryStatus.REVERSED);
        List<Week> weeks = activities.findByInternshipIdOrderByWeekStartAsc(internship.getId()).stream()
                .map(activity -> new Week(activity.getWeekStart(), cleanText(activity.getDescriptionHtml()),
                        cleanText(activity.getReflectionHtml())))
                .toList();
        Optional<NotebookFinalSection> section = sections.findByInternshipId(internship.getId());
        String companyDescription = section.map(NotebookFinalSection::getCompanyDescriptionHtml)
                .map(this::cleanText).orElse("");
        String selfAssessment = section.map(NotebookFinalSection::getSelfAssessmentHtml)
                .map(this::cleanText).orElse("");

        return new NotebookContent(
                internship.getTenantId(),
                intern.getSchool().getName(),
                intern.getName(),
                companies.findById(internship.getCompanyId()).orElseThrow().getName(),
                tutors.findById(internship.getTutorId()).orElseThrow().getName(),
                supervisors.findById(internship.getSupervisorId()).orElseThrow().getName(),
                internship.getStartDate(),
                internship.getEndDate(),
                internship.getRequiredHours(),
                approvedDays(valid),
                weeks,
                companyDescription,
                selfAssessment,
                new Missing(
                        dates(valid, HourRegistryStatus.SUBMITTED),
                        dates(valid, HourRegistryStatus.REJECTED),
                        valid.stream().filter(registry -> registry.getStatus() == HourRegistryStatus.DRAFT).count(),
                        weeksWithoutDescription(internship, weeks),
                        companyDescription.isEmpty(),
                        selfAssessment.isEmpty()));
    }

    private static List<ApprovedDay> approvedDays(List<HourRegistry> registries) {
        return registries.stream()
                .filter(registry -> registry.getStatus() == HourRegistryStatus.APPROVED)
                .map(registry -> new ApprovedDay(registry.getWorkDate(), registry.getStartTime(), registry.getEndTime(),
                        registry.getBreakMinutes(), registry.workedMinutes()))
                .toList();
    }

    private static List<LocalDate> dates(List<HourRegistry> registries, HourRegistryStatus status) {
        return registries.stream()
                .filter(registry -> registry.getStatus() == status)
                .map(HourRegistry::getWorkDate)
                .toList();
    }

    private List<LocalDate> weeksWithoutDescription(Internship internship, List<Week> weeks) {
        Set<LocalDate> described = weeks.stream()
                .filter(week -> !week.descriptionHtml().isEmpty())
                .map(Week::start)
                .collect(Collectors.toSet());
        // o Clock da aplicacao esta na hora de Lisboa, por isso "hoje" e o dia em Lisboa
        LocalDate today = LocalDate.now(clock);
        LocalDate last = today.isBefore(internship.getEndDate()) ? today : internship.getEndDate();
        LocalDate firstMonday = internship.getStartDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return firstMonday.datesUntil(last.isBefore(firstMonday) ? firstMonday : last.plusDays(1),
                        Period.ofWeeks(1))
                .filter(monday -> !described.contains(monday))
                .toList();
    }

    // o texto ja foi sanitizado ao gravar, mas uma linha que nao tenha passado pela API nao pode chegar ao PDF por limpar.
    // Um editor vazio grava "<p></p>" ou "<p><br></p>": ha HTML, mas nao ha texto, e conta como vazio
    private String cleanText(String html) {
        String clean = sanitizer.sanitize(html);
        boolean blank = Jsoup.parseBodyFragment(clean).text().replace('\u00a0', ' ').isBlank();
        return blank ? "" : clean;
    }
}
