package com.simaomonteiro.internshiplogbook.hours;

import com.simaomonteiro.internshiplogbook.intern.Intern;
import com.simaomonteiro.internshiplogbook.intern.InternRepository;
import com.simaomonteiro.internshiplogbook.internship.Internship;
import com.simaomonteiro.internshiplogbook.security.TokenClaims;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// o tutor e o link sao sempre os do JWT, nunca ids que venham no pedido. Um registo de cada vez, sem acao em lote
@RestController
@RequestMapping("/api/tutor")
class TutorController {

    record InternshipResponse(Long id, String internName, LocalDate startDate, LocalDate endDate, int requiredHours) {
    }

    record ReasonRequest(String reason) {
    }

    private final HourRegistryService service;
    private final InternRepository interns;

    TutorController(HourRegistryService service, InternRepository interns) {
        this.service = service;
        this.interns = interns;
    }

    @GetMapping("/internships")
    List<InternshipResponse> internships(@AuthenticationPrincipal Jwt jwt) {
        List<Internship> internships = service.internshipsOfTutor(tutorId(jwt));
        Map<Long, String> names = interns.findAllById(internships.stream().map(Internship::getInternId).toList())
                .stream()
                .collect(Collectors.toMap(Intern::getId, Intern::getName));
        return internships.stream()
                .map(internship -> new InternshipResponse(internship.getId(), names.get(internship.getInternId()),
                        internship.getStartDate(), internship.getEndDate(), internship.getRequiredHours()))
                .toList();
    }

    @GetMapping("/internships/{internshipId}/hour-registries")
    List<HourRegistryResponse> hourRegistries(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId,
                                              @RequestParam(required = false) HourRegistryStatus status) {
        return service.listForTutor(tutorId(jwt), internshipId, status).stream()
                .map(HourRegistryResponse::from)
                .toList();
    }

    @PostMapping("/hour-registries/{id}/approve")
    HourRegistryResponse approve(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return HourRegistryResponse.from(service.approve(tutorId(jwt), linkId(jwt), id));
    }

    @PostMapping("/hour-registries/{id}/reject")
    HourRegistryResponse reject(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                @RequestBody ReasonRequest request) {
        return HourRegistryResponse.from(service.reject(tutorId(jwt), linkId(jwt), id, request.reason()));
    }

    @PostMapping("/hour-registries/{id}/reverse")
    HourRegistryResponse reverse(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                 @RequestBody ReasonRequest request) {
        return HourRegistryResponse.from(service.reverse(tutorId(jwt), id, request.reason()));
    }

    private static long tutorId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }

    private static long linkId(Jwt jwt) {
        return jwt.<Number>getClaim(TokenClaims.LINK_ID).longValue();
    }
}
