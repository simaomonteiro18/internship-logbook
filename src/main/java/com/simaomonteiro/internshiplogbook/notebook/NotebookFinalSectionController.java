package com.simaomonteiro.internshiplogbook.notebook;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/internships/{internshipId}/final-section")
class NotebookFinalSectionController {

    // os limites contam o HTML recebido, antes de sanitizar, para um pedido enorme ser recusado sem ser processado
    record FinalSectionRequest(
            @NotNull @Size(max = 8000) String companyDescriptionHtml,
            @NotNull @Size(max = 8000) String selfAssessmentHtml) {
    }

    record FinalSectionResponse(String companyDescriptionHtml, String selfAssessmentHtml) {

        static final FinalSectionResponse EMPTY = new FinalSectionResponse("", "");

        static FinalSectionResponse from(NotebookFinalSection section) {
            return new FinalSectionResponse(section.getCompanyDescriptionHtml(), section.getSelfAssessmentHtml());
        }
    }

    private final NotebookFinalSectionService service;

    NotebookFinalSectionController(NotebookFinalSectionService service) {
        this.service = service;
    }

    @PutMapping
    FinalSectionResponse save(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId,
                              @Valid @RequestBody FinalSectionRequest request) {
        return FinalSectionResponse.from(service.save(internId(jwt), internshipId,
                request.companyDescriptionHtml(), request.selfAssessmentHtml()));
    }

    @GetMapping
    FinalSectionResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId) {
        return service.find(internId(jwt), internshipId)
                .map(FinalSectionResponse::from)
                .orElse(FinalSectionResponse.EMPTY);
    }

    // o estagiario e sempre o do JWT, nunca um id que venha no pedido
    private static long internId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
