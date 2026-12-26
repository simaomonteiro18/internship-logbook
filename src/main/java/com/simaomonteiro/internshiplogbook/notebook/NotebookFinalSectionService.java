package com.simaomonteiro.internshiplogbook.notebook;

import com.simaomonteiro.internshiplogbook.internship.Internship;
import com.simaomonteiro.internshiplogbook.internship.InternshipRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// sem filtro por escola aqui: o @TenantId restringe todas as consultas a escola da sessao
@Service
public class NotebookFinalSectionService {

    private final NotebookFinalSectionRepository sections;
    private final InternshipRepository internships;
    private final NotebookLock lock;
    private final HtmlSanitizer sanitizer;
    private final Clock clock;

    NotebookFinalSectionService(NotebookFinalSectionRepository sections, InternshipRepository internships,
                                NotebookLock lock, HtmlSanitizer sanitizer, Clock clock) {
        this.sections = sections;
        this.internships = internships;
        this.lock = lock;
        this.sanitizer = sanitizer;
        this.clock = clock;
    }

    @Transactional
    public NotebookFinalSection save(long internId, long internshipId,
                                     String companyDescriptionHtml, String selfAssessmentHtml) {
        Internship internship = internships.findWithLockByIdAndInternId(internshipId, internId)
                .orElseThrow(InternshipNotFoundException::new);
        lock.ensureOpen(internship.getId());
        Instant now = clock.instant();
        NotebookFinalSection section = sections.findByInternshipId(internship.getId())
                .orElseGet(() -> new NotebookFinalSection(internship.getId(), now));
        section.write(sanitizer.sanitize(companyDescriptionHtml), sanitizer.sanitize(selfAssessmentHtml), now);
        return sections.save(section);
    }

    // vazio enquanto o estagiario nao escreveu nada; o 404 fica para o estagio que nao e dele
    @Transactional(readOnly = true)
    public Optional<NotebookFinalSection> find(long internId, long internshipId) {
        Internship internship = internships.findByIdAndInternId(internshipId, internId)
                .orElseThrow(InternshipNotFoundException::new);
        return sections.findByInternshipId(internship.getId());
    }
}
