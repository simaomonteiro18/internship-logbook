package com.simaomonteiro.internshiplogbook.hours;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Objects;

// o que o estagiario regista num dia; so se cria se for coerente, mas nao ha limite de horas (decisao 3)
public record HourEntry(LocalDate workDate, LocalTime startTime, LocalTime endTime, int breakMinutes) {

    public HourEntry {
        Objects.requireNonNull(workDate, "workDate");
        Objects.requireNonNull(startTime, "startTime");
        Objects.requireNonNull(endTime, "endTime");
        if (!endTime.isAfter(startTime)) {
            throw new InvalidHourRegistryException("A hora de saída tem de ser depois da hora de entrada, no mesmo dia.");
        }
        if (breakMinutes < 0) {
            throw new InvalidHourRegistryException("A pausa não pode ser negativa.");
        }
        if (breakMinutes >= Duration.between(startTime, endTime).toMinutes()) {
            throw new InvalidHourRegistryException("A pausa tem de ser menor do que o tempo entre a entrada e a saída.");
        }
    }

    public long workedMinutes() {
        return Duration.between(startTime, endTime).toMinutes() - breakMinutes;
    }
}
