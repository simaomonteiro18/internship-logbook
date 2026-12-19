package com.simaomonteiro.internshiplogbook.intern;

import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/interns")
class InternController {

    record InternResponse(Long id, String name, String email) {

        static InternResponse from(Intern intern) {
            return new InternResponse(intern.getId(), intern.getName(), intern.getEmail());
        }
    }

    private final InternRepository internRepository;

    InternController(InternRepository internRepository) {
        this.internRepository = internRepository;
    }

    // sem filtro por escola aqui: o @TenantId restringe a consulta a escola do JWT
    @GetMapping
    List<InternResponse> list() {
        return internRepository.findAll(Sort.by("name")).stream()
                .map(InternResponse::from)
                .toList();
    }
}
