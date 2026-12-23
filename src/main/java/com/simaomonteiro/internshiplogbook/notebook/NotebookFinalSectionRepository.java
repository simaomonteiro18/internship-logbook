package com.simaomonteiro.internshiplogbook.notebook;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotebookFinalSectionRepository extends JpaRepository<NotebookFinalSection, Long> {

    Optional<NotebookFinalSection> findByInternshipId(Long internshipId);
}
