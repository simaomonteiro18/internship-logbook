package com.simaomonteiro.internshiplogbook.notebook;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// num caminho proprio, para a regra /api/internships/** continuar so para o estagiario
@RestController
@RequestMapping("/api/supervisor/internships/{internshipId}/notebook")
class SupervisorNotebookController {

    record ReopenRequest(@NotBlank @Size(max = NotebookReopening.MAX_REASON_LENGTH) String reason) {
    }

    private final NotebookDeliveryService deliveries;
    private final NotebookReopeningService reopenings;

    SupervisorNotebookController(NotebookDeliveryService deliveries, NotebookReopeningService reopenings) {
        this.deliveries = deliveries;
        this.reopenings = reopenings;
    }

    @GetMapping("/deliveries")
    List<DeliveryResponse> list(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId) {
        return deliveries.listForSupervisor(supervisorId(jwt), internshipId).stream()
                .map(DeliveryResponse::from)
                .toList();
    }

    @GetMapping("/deliveries/{version}/pdf")
    ResponseEntity<byte[]> download(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId,
                                    @PathVariable int version) {
        return DeliveredPdfResponse.of(internshipId, version,
                deliveries.downloadForSupervisor(supervisorId(jwt), internshipId, version));
    }

    @PostMapping("/reopen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reopen(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId,
                @Valid @RequestBody ReopenRequest request) {
        reopenings.reopen(supervisorId(jwt), internshipId, request.reason());
    }

    // o professor e sempre o do JWT, nunca um id que venha no pedido
    private static long supervisorId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
