package com.simaomonteiro.internshiplogbook.notebook;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WeeklyActivityRepository extends JpaRepository<WeeklyActivity, Long> {

    Optional<WeeklyActivity> findByInternshipIdAndWeekStart(Long internshipId, LocalDate weekStart);

    List<WeeklyActivity> findByInternshipIdOrderByWeekStartAsc(Long internshipId);
}
