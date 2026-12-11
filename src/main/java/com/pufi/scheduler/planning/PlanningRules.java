package com.pufi.scheduler.planning;

import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.math.BigDecimal;
import java.math.RoundingMode;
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

    boolean countsRestDays() {
        return restAccounting == RestAccounting.DAYS;
    }

    public String elapsedRestHours() {
        if (elapsedRestMinutes == null) return "";
        // Two decimal places are sufficient to round-trip every whole minute.
        return BigDecimal.valueOf(elapsedRestMinutes).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString();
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

}
