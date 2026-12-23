package com.simaomonteiro.internshiplogbook.hours;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDate;
import java.time.LocalTime;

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
