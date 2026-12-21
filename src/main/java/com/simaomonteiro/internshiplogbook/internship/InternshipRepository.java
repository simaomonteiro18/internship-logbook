package com.simaomonteiro.internshiplogbook.internship;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InternshipRepository extends JpaRepository<Internship, Long> {

    Optional<Internship> findByIdAndInternId(Long id, Long internId);
}
