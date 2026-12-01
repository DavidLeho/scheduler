package com.pufi.scheduler.planning;

import java.time.LocalDate;
import java.util.List;

public record SchedulePreview(int year, int month, int skippedDays, List<Suggestion> suggestions) {

    public record Suggestion(
            LocalDate date,
            Long employeeId,
            String employeeName,
            Long shiftTypeId,
            String shiftCode,
            double hours
    ) {
    }
}
