package com.simaomonteiro.internshiplogbook.hours;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface HourRegistryRepository extends JpaRepository<HourRegistry, Long> {

    Optional<HourRegistry> findByIdAndInternshipId(Long id, Long internshipId);

    List<HourRegistry> findByInternshipIdOrderByWorkDateAscIdAsc(Long internshipId);

    List<HourRegistry> findByInternshipIdAndStatus(Long internshipId, HourRegistryStatus status);

    List<HourRegistry> findByInternshipIdAndStatusOrderByWorkDateAscIdAsc(Long internshipId, HourRegistryStatus status);

    List<HourRegistry> findByInternshipIdAndStatusNotOrderByWorkDateAscIdAsc(Long internshipId, HourRegistryStatus status);

    @Query("""
            SELECT DISTINCT i.tutorId FROM HourRegistry h JOIN Internship i ON i.id = h.internshipId
            WHERE h.status = :status
            ORDER BY i.tutorId
            """)
    List<Long> findTutorIdsByStatus(HourRegistryStatus status);
}
