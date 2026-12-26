package com.simaomonteiro.internshiplogbook.internship;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface InternshipRepository extends JpaRepository<Internship, Long> {

    Optional<Internship> findByIdAndInternId(Long id, Long internId);

    // a linha do estagio fica bloqueada ate ao fim da transacao: dois PUT simultaneos do mesmo texto esperam um pelo
    // outro, e o segundo encontra a linha que o primeiro criou em vez de bater na UNIQUE
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Internship> findWithLockByIdAndInternId(Long id, Long internId);

    Optional<Internship> findByIdAndSupervisorId(Long id, Long supervisorId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Internship> findWithLockByIdAndSupervisorId(Long id, Long supervisorId);

    Optional<Internship> findByIdAndTutorId(Long id, Long tutorId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Internship> findWithLockByIdAndTutorId(Long id, Long tutorId);

    List<Internship> findByTutorIdOrderByStartDateAscIdAsc(Long tutorId);
}
