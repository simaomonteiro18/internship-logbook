package com.simaomonteiro.internshiplogbook.notebook;

import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/internships/{internshipId}/notebook/deliveries")
class NotebookDeliveryController {

    record DeliveredResponse(int version, Instant deliveredAt, String sha256) {
    }

    private final NotebookDeliveryService service;

    NotebookDeliveryController(NotebookDeliveryService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    DeliveredResponse deliver(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId) {
        NotebookDelivery delivery = service.deliver(internId(jwt), internshipId);
        return new DeliveredResponse(delivery.getVersion(), delivery.getDeliveredAt(), delivery.getSha256());
    }

    @GetMapping
    List<DeliveryResponse> list(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId) {
        return service.list(internId(jwt), internshipId).stream()
                .map(DeliveryResponse::from)
                .toList();
    }

    @GetMapping("/{version}/pdf")
    ResponseEntity<byte[]> download(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId,
                                    @PathVariable int version) {
        return DeliveredPdfResponse.of(internshipId, version, service.download(internId(jwt), internshipId, version));
    }

    // o estagiario e sempre o do JWT, nunca um id que venha no pedido
    private static long internId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
