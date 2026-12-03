package com.pufi.scheduler.planning;

import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;

@Embeddable
public record PlanningRules(Integer weekdayDay, Integer weekdayNight, Integer weekendDay, Integer weekendNight,
                            Integer holidayDay, Integer holidayNight, Boolean holidayOverridesWeekend,
                            Integer elapsedRestMinutes,
                            @Enumerated(EnumType.STRING) Mode calendarRestMode, Integer calendarRestDays,
                            Integer calendarRestWeight, Boolean calendarRestBlocksStandby,
                            @Enumerated(EnumType.STRING) Mode sundayRestMode, Integer sundayRestMinimum,
                            Integer sundayRestWeight, Boolean standbyPreventsSundayRest,
                            Boolean vacationCountsAsSundayRest,
                            Integer weekdayOffice, Integer weekendOffice, Integer holidayOffice,
                            Integer weekdayStandbyDay, Integer weekdayStandbyNight,
                            Integer weekendStandbyDay, Integer weekendStandbyNight,
                            Integer holidayStandbyDay, Integer holidayStandbyNight,
                            Integer monthlyStandbyLimitHours, Integer workdayHours,
                            Integer monthlyWorkShortfallHours, Integer monthlyWorkExcessHours,
                            Integer maximumShiftHours, Integer consecutiveRestMinimumHours,
                            Integer officeTargetPercent, Integer officeTolerancePoints,
                            Integer workBalanceHoursWeight, Integer workBalanceShiftWeight, Integer standbyBalanceHoursWeight,
                            Integer weekendBalanceMonths, Integer weekendBalanceHoursWeight,
                            Integer weekendBalanceShiftWeight,
                            Integer weeklyReferenceMonths, Integer averageWeeklyWorkHours, Integer elevatedAverageWeeklyWorkHours,
                            Integer minimumWeeklyRestHours, Integer averageWeeklyRestHours,
                            Boolean standbyInterruptsWeeklyRest, String weeklyReferenceStart,
                            @Enumerated(EnumType.STRING) RestAccounting restAccounting,
                            Integer minimumRestDaysPerWeek, Integer minimumRestDaysPerMonth, Boolean standbyCountsAsRestDay, Boolean vacationCountsAsRestDay) {
    public enum Mode { OFF, REQUIRED, PREFERRED }
    public enum RestAccounting { CONTINUOUS, DAYS }

    public PlanningRules {
        holidayOverridesWeekend = Boolean.TRUE.equals(holidayOverridesWeekend);
        calendarRestBlocksStandby = Boolean.TRUE.equals(calendarRestBlocksStandby);
        standbyPreventsSundayRest = Boolean.TRUE.equals(standbyPreventsSundayRest);
        vacationCountsAsSundayRest = Boolean.TRUE.equals(vacationCountsAsSundayRest);
        standbyInterruptsWeeklyRest = Boolean.TRUE.equals(standbyInterruptsWeeklyRest);
        restAccounting = restAccounting == null ? RestAccounting.CONTINUOUS : restAccounting;
        standbyCountsAsRestDay = Boolean.TRUE.equals(standbyCountsAsRestDay);
        vacationCountsAsRestDay = Boolean.TRUE.equals(vacationCountsAsRestDay);
        if (weeklyReferenceStart != null && weeklyReferenceStart.isBlank()) weeklyReferenceStart = null;
    }

    public boolean isValid() {
        return within(weekdayDay, 1000) && within(weekdayNight, 1000)
                && within(weekendDay, 1000) && within(weekendNight, 1000)
                && within(holidayDay, 1000) && within(holidayNight, 1000)
                && within(weekdayOffice, 1000) && within(weekendOffice, 1000) && within(holidayOffice, 1000)
                && within(weekdayStandbyDay, 1000) && within(weekdayStandbyNight, 1000)
                && within(weekendStandbyDay, 1000) && within(weekendStandbyNight, 1000)
                && within(holidayStandbyDay, 1000) && within(holidayStandbyNight, 1000)
                && within(monthlyStandbyLimitHours, 1000)
                && (workdayHours == null || workdayHours > 0 && workdayHours <= 24)
                && within(monthlyWorkShortfallHours, 1000) && within(monthlyWorkExcessHours, 1000)
                && (workdayHours != null || monthlyWorkShortfallHours == null && monthlyWorkExcessHours == null)
                && (maximumShiftHours == null || maximumShiftHours > 0 && maximumShiftHours <= 24)
                && (consecutiveRestMinimumHours == null || consecutiveRestMinimumHours > 0 && consecutiveRestMinimumHours <= 48)
                && (officeTargetPercent == null ? officeTolerancePoints == null
                        : officeTargetPercent > 0 && officeTargetPercent <= 100 && within(officeTolerancePoints, officeTargetPercent))
                && within(workBalanceHoursWeight, 1000) && within(workBalanceShiftWeight, 1000)
                && within(standbyBalanceHoursWeight, 1000)
                && (weekendBalanceMonths == null || weekendBalanceMonths >= 1 && weekendBalanceMonths <= 12)
                && within(weekendBalanceHoursWeight, 1000) && within(weekendBalanceShiftWeight, 1000)
                && (weekendBalanceMonths != null || !positive(weekendBalanceHoursWeight) && !positive(weekendBalanceShiftWeight))
                && (weeklyReferenceMonths == null || weeklyReferenceMonths >= 1 && weeklyReferenceMonths <= 12)
                && within(averageWeeklyWorkHours, 168) && within(elevatedAverageWeeklyWorkHours, 168)
                && (!positive(elevatedAverageWeeklyWorkHours) || positive(averageWeeklyWorkHours)
                        && elevatedAverageWeeklyWorkHours > averageWeeklyWorkHours)
                && within(minimumWeeklyRestHours, 168)
                && within(averageWeeklyRestHours, 168)
                && (weeklyReferenceStart == null || weeklyAnchor() != null)
                && within(minimumRestDaysPerWeek, 7) && within(minimumRestDaysPerMonth, 31)
                && (!positive(averageWeeklyWorkHours) && (countsRestDays()
                        || !positive(minimumWeeklyRestHours) && !positive(averageWeeklyRestHours))
                        || weeklyReferenceMonths != null && weeklyAnchor() != null)
                && within(elapsedRestMinutes, 1440)
                && validPolicy(calendarRestMode, calendarRestDays, 31, calendarRestWeight)
                && validPolicy(sundayRestMode, sundayRestMinimum, 5, sundayRestWeight);
    }

    boolean countsRestDays() {
        return restAccounting == RestAccounting.DAYS;
    }

    YearMonth weeklyAnchor() {
        if (weeklyReferenceStart == null) return null;
        try {
            YearMonth month = YearMonth.parse(weeklyReferenceStart);
            return month.getYear() > 0 && month.getYear() <= 9999 ? month : null;
        } catch (DateTimeParseException invalid) {
            return null;
        }
    }

    private static boolean positive(Integer value) {
        return value != null && value > 0;
    }

    private static boolean within(Integer value, int maximum) {
        return value == null || value >= 0 && value <= maximum;
    }

    private static boolean validPolicy(Mode mode, Integer amount, int maximum, Integer weight) {
        return mode != null && within(amount, maximum) && within(weight, 10000)
                && (mode == Mode.OFF || amount != null && amount > 0)
                && (mode != Mode.PREFERRED || weight != null && weight > 0);
    }
}
