package com.pufi.scheduler.planning;

import java.util.Set;

public enum PlanningRuleGroup {
    STAFFING("Minimumlétszám", "weekdayDay", "weekendDay", "holidayDay", "weekdayNight", "weekendNight", "holidayNight"),
    SKILL_COVERAGE("Készséglefedettség", "dailySkills", "daySkills", "nightSkills"),
    OFFICE_STAFFING("Irodai minimumlétszám", "weekdayOffice", "weekendOffice", "holidayOffice"),
    WEEKDAY_STANDBY("Készenléti minimum hétköznap", "weekdayStandbyDay", "weekdayStandbyNight", "weekdayStandbyShiftIds"),
    WEEKEND_STANDBY("Készenléti minimum hétvégén", "weekendStandbyDay", "weekendStandbyNight", "weekendStandbyShiftIds"),
    HOLIDAY_STANDBY("Készenléti minimum ünnepnapon", "holidayStandbyDay", "holidayStandbyNight", "holidayStandbyShiftIds"),
    MONTHLY_STANDBY_LIMIT("Havi készenléti órakorlát", "monthlyStandbyLimitHours"),
    MONTHLY_WORK_HOURS("Havi munkaidőkeret", "workdayHours", "monthlyWorkShortfallHours", "monthlyWorkExcessHours"),
    WEEKLY_WORK_HOURS("Heti munkaidőkeret", "averageWeeklyWorkHours", "elevatedAverageWeeklyWorkHours"),
    MAXIMUM_SHIFT_LENGTH("Maximális műszakhossz", "maximumShiftHours"),
    MONTHLY_SHIFT_LIMITS("Havi műszakdarab-korlát", "limits"),
    ELAPSED_REST("Műszakok közötti pihenő", "elapsedRestMinutes", "elapsedRestHours"),
    CONSECUTIVE_REST("Gördülő pihenőkorlát", "consecutiveRestMinimumHours"),
    WEEKLY_REST("Heti pihenő", "restAccounting", "minimumRestDaysPerWeek", "minimumRestDaysPerMonth", "standbyCountsAsRestDay", "vacationCountsAsRestDay", "minimumWeeklyRestHours", "averageWeeklyRestHours", "standbyInterruptsWeeklyRest"),
    CALENDAR_REST("Pihenőnapok kijelölt műszakok után", "calendarRestMode", "calendarRestDays", "calendarRestWeight", "calendarRestBlocksStandby", "restTriggerShiftIds"),
    SUNDAY_REST("Szabad vasárnapok", "sundayRestMode", "sundayRestMinimum", "sundayRestWeight", "standbyPreventsSundayRest", "vacationCountsAsSundayRest"),
    OFFICE_SHARE("Havi irodai arány", "officeTargetPercent", "officeTolerancePoints"),
    MONTHLY_WORK_BALANCE("Havi terhelés kiegyenlítése", "workBalanceHoursWeight", "workBalanceShiftWeight"),
    STANDBY_BALANCE("Készenléti terhelés kiegyenlítése", "standbyBalanceHoursWeight"),
    WEEKEND_BALANCE("Többhavi hétvégi terhelés", "weekendBalanceMonths", "weekendBalanceHoursWeight", "weekendBalanceShiftWeight");

    private final String label;
    private final Set<String> fields;

    PlanningRuleGroup(String label, String... fields) {
        this.label = label;
        this.fields = Set.of(fields);
    }

    public String label() {
        return label;
    }

    static PlanningRuleGroup forField(String field) {
        int index = field.indexOf('[');
        String fieldName = index < 0 ? field : field.substring(0, index);
        for (PlanningRuleGroup group : values()) {
            if (group.fields.contains(fieldName)) return group;
        }
        return null;
    }
}
