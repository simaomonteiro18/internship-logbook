package com.simaomonteiro.internshiplogbook.hours;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HourRegistryRepository extends JpaRepository<HourRegistry, Long> {

    Optional<HourRegistry> findByIdAndInternshipId(Long id, Long internshipId);

    List<HourRegistry> findByInternshipIdOrderByWorkDateAscIdAsc(Long internshipId);

    List<HourRegistry> findByInternshipIdAndStatus(Long internshipId, HourRegistryStatus status);

    List<HourRegistry> findByInternshipIdAndStatusOrderByWorkDateAscIdAsc(Long internshipId, HourRegistryStatus status);

    List<HourRegistry> findByInternshipIdAndStatusNotOrderByWorkDateAscIdAsc(Long internshipId, HourRegistryStatus status);
}
