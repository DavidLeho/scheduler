package com.pufi.scheduler;

import jakarta.persistence.Embeddable;
import java.time.LocalTime;
import org.springframework.format.annotation.DateTimeFormat;

@Embeddable
public record ShiftPlanningDetails(
        @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime startTime,
        @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime endTime,
        Boolean endsNextDay,
        Double creditedWorkHours,
        Double standbyHours,
        Boolean countsTowardDayStaffing,
        Boolean countsTowardNightStaffing
) {
    boolean isEmpty() {
        return startTime == null && endTime == null && endsNextDay == null
                && creditedWorkHours == null && standbyHours == null
                && countsTowardDayStaffing == null && countsTowardNightStaffing == null;
    }

    String validationMessage() {
        boolean overnight = Boolean.TRUE.equals(endsNextDay);
        if ((startTime == null) != (endTime == null) || (overnight && startTime == null)) {
            return "A kezdési és befejezési időt együtt add meg.";
        }
        if (startTime != null && (overnight ? endTime.isAfter(startTime) : !endTime.isAfter(startTime))) {
            return "A befejezésnek a kezdés után kell lennie, legfeljebb 24 órával.";
        }
        if (invalidHours(creditedWorkHours) || invalidHours(standbyHours)) {
            return "Az elszámolt munkaóra és a készenléti óra nem lehet negatív vagy nem véges.";
        }
        return null;
    }

    private static boolean invalidHours(Double hours) {
        return hours != null && (!Double.isFinite(hours) || hours < 0);
    }
}
