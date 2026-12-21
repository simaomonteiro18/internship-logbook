package com.simaomonteiro.internshiplogbook.hours;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/internships/{internshipId}")
class HourRegistryController {

    record HourRegistryRequest(
            @NotNull LocalDate workDate,
            @NotNull @JsonFormat(pattern = "HH:mm") LocalTime startTime,
            @NotNull @JsonFormat(pattern = "HH:mm") LocalTime endTime,
            @NotNull @PositiveOrZero Integer breakMinutes) {

        HourEntry toEntry() {
            return new HourEntry(workDate, startTime, endTime, breakMinutes);
        }
    }

    record HourRegistryResponse(
            Long id,
            LocalDate workDate,
            @JsonFormat(pattern = "HH:mm") LocalTime startTime,
            @JsonFormat(pattern = "HH:mm") LocalTime endTime,
            int breakMinutes,
            long workedMinutes,
            HourRegistryStatus status,
            String rejectionReason,
            String reversalReason) {

        static HourRegistryResponse from(HourRegistry registry) {
            return new HourRegistryResponse(registry.getId(), registry.getWorkDate(), registry.getStartTime(),
                    registry.getEndTime(), registry.getBreakMinutes(), registry.workedMinutes(), registry.getStatus(),
                    registry.getRejectionReason(), registry.getReversalReason());
        }
    }

    private final HourRegistryService service;

    HourRegistryController(HourRegistryService service) {
        this.service = service;
    }

    @PostMapping("/hour-registries")
    @ResponseStatus(HttpStatus.CREATED)
    HourRegistryResponse create(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId,
                                @Valid @RequestBody HourRegistryRequest request) {
        return HourRegistryResponse.from(service.create(internId(jwt), internshipId, request.toEntry()));
    }

    @PutMapping("/hour-registries/{id}")
    HourRegistryResponse edit(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId, @PathVariable long id,
                              @Valid @RequestBody HourRegistryRequest request) {
        return HourRegistryResponse.from(service.edit(internId(jwt), internshipId, id, request.toEntry()));
    }

    @DeleteMapping("/hour-registries/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId, @PathVariable long id) {
        service.delete(internId(jwt), internshipId, id);
    }

    @PostMapping("/hour-registries/{id}/submit")
    HourRegistryResponse submit(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId, @PathVariable long id) {
        return HourRegistryResponse.from(service.submit(internId(jwt), internshipId, id));
    }

    @GetMapping("/hour-registries")
    List<HourRegistryResponse> list(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId) {
        return service.list(internId(jwt), internshipId).stream()
                .map(HourRegistryResponse::from)
                .toList();
    }

    @GetMapping("/hours-summary")
    HoursSummary summary(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId) {
        return service.summary(internId(jwt), internshipId);
    }

    // o estagiario e sempre o do JWT, nunca um id que venha no pedido
    private static long internId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }

    @ExceptionHandler(HourRegistryNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    ProblemDetail notFound(HourRegistryNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(InvalidHourRegistryException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ProblemDetail invalid(InvalidHourRegistryException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler({HourRegistryStateException.class, DuplicateWorkDateException.class})
    @ResponseStatus(HttpStatus.CONFLICT)
    ProblemDetail conflict(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }
}
