package com.simaomonteiro.internshiplogbook.hours;

import com.simaomonteiro.internshiplogbook.company.CompanyTutor;
import com.simaomonteiro.internshiplogbook.company.CompanyTutorRepository;
import com.simaomonteiro.internshiplogbook.internship.Internship;
import com.simaomonteiro.internshiplogbook.internship.InternshipRepository;
import com.simaomonteiro.internshiplogbook.notebook.NotebookLock;
import com.simaomonteiro.internshiplogbook.outbox.Outbox;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// sem filtro por escola aqui: o @TenantId restringe todas as consultas a escola da sessao
@Service
public class HourRegistryService {

    static final String UNIQUE_WORK_DATE = "uk_hour_registry_internship_work_date";

    private final HourRegistryRepository registries;
    private final InternshipRepository internships;
    private final CompanyTutorRepository tutors;
    private final NotebookLock notebookLock;
    private final Outbox outbox;
    private final Clock clock;

    HourRegistryService(HourRegistryRepository registries, InternshipRepository internships,
                        CompanyTutorRepository tutors, NotebookLock notebookLock, Outbox outbox, Clock clock) {
        this.registries = registries;
        this.internships = internships;
        this.tutors = tutors;
        this.notebookLock = notebookLock;
        this.outbox = outbox;
        this.clock = clock;
    }

    // estagiario

    @Transactional
    public HourRegistry create(long internId, long internshipId, HourEntry entry) {
        Internship internship = openInternshipOf(internId, internshipId);
        validateDate(internship, entry.workDate());
        return saveChecked(new HourRegistry(internship.getId(), entry, clock.instant()));
    }

    @Transactional
    public HourRegistry edit(long internId, long internshipId, long id, HourEntry entry) {
        Internship internship = openInternshipOf(internId, internshipId);
        HourRegistry registry = registryOf(internship, id);
        validateDate(internship, entry.workDate());
        registry.edit(entry, clock.instant());
        return saveChecked(registry);
    }

    @Transactional
    public void delete(long internId, long internshipId, long id) {
        HourRegistry registry = registryOf(openInternshipOf(internId, internshipId), id);
        registry.ensureDeletable();
        registries.delete(registry);
    }

    @Transactional
    public HourRegistry submit(long internId, long internshipId, long id) {
        HourRegistry registry = registryOf(openInternshipOf(internId, internshipId), id);
        registry.submit(clock.instant());
        return registry;
    }

    @Transactional(readOnly = true)
    public List<HourRegistry> list(long internId, long internshipId) {
        Internship internship = internshipOf(internId, internshipId);
        return registries.findByInternshipIdOrderByWorkDateAscIdAsc(internship.getId());
    }

    // so os APPROVED contam: um registo REVERSED ou ainda por validar nunca entra no total (decisao 3)
    @Transactional(readOnly = true)
    public HoursSummary summary(long internId, long internshipId) {
        Internship internship = internshipOf(internId, internshipId);
        long approvedMinutes = registries.findByInternshipIdAndStatus(internship.getId(), HourRegistryStatus.APPROVED)
                .stream()
                .mapToLong(HourRegistry::workedMinutes)
                .sum();
        return new HoursSummary(approvedMinutes, internship.getRequiredHours());
    }

    // tutor: so os estagios de que e tutor; um registo de outro estagio da 404, como se nao existisse

    @Transactional(readOnly = true)
    public List<Internship> internshipsOfTutor(long tutorId) {
        return internships.findByTutorIdOrderByStartDateAscIdAsc(tutorId);
    }

    // status null lista todos menos os DRAFT: um rascunho e so do estagiario, e por isso que se pode apagar (decisao 3)
    @Transactional(readOnly = true)
    public List<HourRegistry> listForTutor(long tutorId, long internshipId, HourRegistryStatus status) {
        Internship internship = internships.findByIdAndTutorId(internshipId, tutorId)
                .orElseThrow(HourRegistryNotFoundException::new);
        if (status == HourRegistryStatus.DRAFT) {
            return List.of();
        }
        return status == null
                ? registries.findByInternshipIdAndStatusNotOrderByWorkDateAscIdAsc(internship.getId(), HourRegistryStatus.DRAFT)
                : registries.findByInternshipIdAndStatusOrderByWorkDateAscIdAsc(internship.getId(), status);
    }

    @Transactional
    public HourRegistry approve(long tutorId, long viaLinkId, long id) {
        HourRegistry registry = registryOfTutor(tutorId, id);
        registry.approve(tutor(tutorId), viaLinkId, clock.instant());
        return registry;
    }

    // o aviso ao estagiario fica no outbox na mesma transacao: ou ficam a rejeicao e o email, ou nenhum (decisao 5)
    @Transactional
    public HourRegistry reject(long tutorId, long viaLinkId, long id, String reason) {
        HourRegistry registry = registryOfTutor(tutorId, id);
        registry.reject(tutor(tutorId), viaLinkId, reason, clock.instant());
        outbox.registryRejected(registry.getTenantId(), registry.getId(), registry.getInternshipId(),
                registry.getWorkDate(), registry.getRejectionReason());
        return registry;
    }

    // com o caderno entregue, as horas do PDF deixavam de ser as aprovadas: o professor reabre primeiro (decisao 7). A
    // linha do estagio fica bloqueada, para uma entrega nao ser gravada a meio da reversao
    @Transactional
    public HourRegistry reverse(long tutorId, long id, String reason) {
        HourRegistry registry = registries.findById(id).orElseThrow(HourRegistryNotFoundException::new);
        Internship internship = internships.findWithLockByIdAndTutorId(registry.getInternshipId(), tutorId)
                .orElseThrow(HourRegistryNotFoundException::new);
        notebookLock.ensureReversible(internship.getId());
        registry.reverse(tutor(tutorId), reason, clock.instant());
        outbox.registryReversed(registry.getTenantId(), registry.getId(), registry.getInternshipId(),
                registry.getWorkDate(), registry.getReversalReason());
        return registry;
    }

    private Internship internshipOf(long internId, long internshipId) {
        return internships.findByIdAndInternId(internshipId, internId)
                .orElseThrow(HourRegistryNotFoundException::new);
    }

    // para escrever: com o caderno entregue, o estagiario nao mexe nos registos (decisao 7). A linha do estagio fica
    // bloqueada, para uma entrega nao ser gravada a meio desta escrita
    private Internship openInternshipOf(long internId, long internshipId) {
        Internship internship = internships.findWithLockByIdAndInternId(internshipId, internId)
                .orElseThrow(HourRegistryNotFoundException::new);
        notebookLock.ensureOpen(internship.getId());
        return internship;
    }

    private HourRegistry registryOf(Internship internship, long id) {
        return registries.findByIdAndInternshipId(id, internship.getId())
                .orElseThrow(HourRegistryNotFoundException::new);
    }

    private HourRegistry registryOfTutor(long tutorId, long id) {
        HourRegistry registry = registries.findById(id).orElseThrow(HourRegistryNotFoundException::new);
        internships.findByIdAndTutorId(registry.getInternshipId(), tutorId)
                .orElseThrow(HourRegistryNotFoundException::new);
        return registry;
    }

    private CompanyTutor tutor(long tutorId) {
        return tutors.findById(tutorId).orElseThrow(HourRegistryNotFoundException::new);
    }

    private void validateDate(Internship internship, LocalDate workDate) {
        if (!internship.covers(workDate)) {
            throw new InvalidHourRegistryException("A data tem de estar dentro do período do estágio, de "
                    + internship.getStartDate() + " a " + internship.getEndDate() + ".");
        }
        if (workDate.isAfter(LocalDate.now(clock))) {
            throw new InvalidHourRegistryException("A data não pode ser no futuro.");
        }
    }

    // o indice unico e a unica garantia contra dois pedidos simultaneos para o mesmo dia, por isso e ele que decide
    private HourRegistry saveChecked(HourRegistry registry) {
        try {
            return registries.saveAndFlush(registry);
        } catch (DataIntegrityViolationException e) {
            if (violates(e, UNIQUE_WORK_DATE)) {
                throw new DuplicateWorkDateException();
            }
            throw e;
        }
    }

    private static boolean violates(Throwable exception, String constraint) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && constraint.equals(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }
}
