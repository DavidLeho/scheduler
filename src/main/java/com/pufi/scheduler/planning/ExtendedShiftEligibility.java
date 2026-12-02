package com.pufi.scheduler.planning;

import com.pufi.scheduler.Employee;
import com.pufi.scheduler.ShiftType;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;

public final class ExtendedShiftEligibility {
    private ExtendedShiftEligibility() {}

    public enum Result { ALLOWED, EXTENDED_SHIFT_TYPE_NOT_ELIGIBLE, EXTENDED_SHIFT_AGREEMENT_REQUIRED }

    public static boolean requiresAgreement(ShiftType shift) {
        if (shift.isStandby() || ScheduleEntry.isRestCode(shift.getCode())) return false;
        var details = shift.getPlanningDetails();
        if (details == null || details.startTime() == null || details.endTime() == null) {
            return ScheduleEntry.isTwentyFourHours(shift.getCode(), shift.getHours());
        }
        LocalDate anchor = LocalDate.EPOCH;
        var end = (Boolean.TRUE.equals(details.endsNextDay()) ? anchor.plusDays(1) : anchor).atTime(details.endTime());
        return Duration.between(anchor.atTime(details.startTime()), end).equals(Duration.ofHours(24));
    }

    public static boolean coversNextDate(ShiftType shift) {
        var details = shift.getPlanningDetails();
        // Legacy types have a duration but no start time, so require coverage on both dates.
        return details == null || details.startTime() == null || details.endTime() == null
                || Boolean.TRUE.equals(details.endsNextDay()) && !LocalTime.MIDNIGHT.equals(details.endTime());
    }

    public static Result check(Employee employee, ShiftType shift, LocalDate date) {
        return check(employee, shift.getId(), shift, date);
    }

    public static Result check(Employee employee, Long shiftTypeId, ShiftType shift, LocalDate date) {
        if (!requiresAgreement(shift)) return Result.ALLOWED;
        if (!employee.getEligibleShiftIds().contains(shiftTypeId)) return Result.EXTENDED_SHIFT_TYPE_NOT_ELIGIBLE;
        LocalDate last = coversNextDate(shift) ? date.plusDays(1) : date;
        boolean covered = employee.workAgreements().stream().anyMatch(agreement ->
                agreement.extendedShiftAllowed() && agreement.covers(date, last));
        return covered ? Result.ALLOWED : Result.EXTENDED_SHIFT_AGREEMENT_REQUIRED;
    }
}
