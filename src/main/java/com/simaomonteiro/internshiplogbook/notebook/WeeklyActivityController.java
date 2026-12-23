package com.simaomonteiro.internshiplogbook.notebook;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/internships/{internshipId}/weekly-activities")
class WeeklyActivityController {

    // os limites contam o HTML recebido, antes de sanitizar, para um pedido enorme ser recusado sem ser processado
    record WeeklyActivityRequest(
            @NotNull @Size(max = 5000) String descriptionHtml,
            @NotNull @Size(max = 3000) String reflectionHtml) {
    }

    record WeeklyActivityResponse(LocalDate weekStart, String descriptionHtml, String reflectionHtml) {

        static WeeklyActivityResponse from(WeeklyActivity activity) {
            return new WeeklyActivityResponse(activity.getWeekStart(), activity.getDescriptionHtml(),
                    activity.getReflectionHtml());
        }
    }

    private final WeeklyActivityService service;

    WeeklyActivityController(WeeklyActivityService service) {
        this.service = service;
    }

    @PutMapping("/{weekStart}")
    WeeklyActivityResponse save(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId,
                                @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart,
                                @Valid @RequestBody WeeklyActivityRequest request) {
        return WeeklyActivityResponse.from(service.save(internId(jwt), internshipId, weekStart,
                request.descriptionHtml(), request.reflectionHtml()));
    }

    @GetMapping
    List<WeeklyActivityResponse> list(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId) {
        return service.list(internId(jwt), internshipId).stream()
                .map(WeeklyActivityResponse::from)
                .toList();
    }

    // o estagiario e sempre o do JWT, nunca um id que venha no pedido
    private static long internId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
