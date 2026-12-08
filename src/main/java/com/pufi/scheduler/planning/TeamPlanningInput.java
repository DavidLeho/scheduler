package com.pufi.scheduler.planning;

import static com.pufi.scheduler.planning.PlanningRuleGroup.*;

import com.pufi.scheduler.ShiftPlanningDetails;
import com.pufi.scheduler.Skill;
import java.util.List;
import com.pufi.scheduler.pilot.RuleProfile;
import com.pufi.scheduler.pilot.RuleProfile.CalendarRest;
import com.pufi.scheduler.pilot.RuleProfile.DayType;
import com.pufi.scheduler.pilot.RuleProfile.Mode;
import com.pufi.scheduler.pilot.RuleProfile.Policy;
import com.pufi.scheduler.pilot.ShiftType;
import com.pufi.scheduler.pilot.ShiftType.Kind;
import com.pufi.scheduler.pilot.ShiftType.Location;
import com.pufi.scheduler.pilot.ShiftType.Period;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

final class TeamPlanningInput {
    private TeamPlanningInput() {}

    static RuleProfile rules(TeamRuleProfile profile, List<Skill> skills) {
        PlanningRules settings = profile.getRules();
        var disabled = profile.getDisabledGroups();
        Policy off = new Policy(Mode.OFF, 0);
        Policy calendar = disabled.contains(CALENDAR_REST) ? off : policy(settings.calendarRestMode(), settings.calendarRestWeight());
        Policy sunday = disabled.contains(SUNDAY_REST) ? off : policy(settings.sundayRestMode(), settings.sundayRestWeight());
        Integer standbyLimit = enabledValue(disabled, MONTHLY_STANDBY_LIMIT, settings.monthlyStandbyLimitHours());
        Integer workdayHours = enabledValue(disabled, MONTHLY_WORK_HOURS, settings.workdayHours());
        Integer officeTarget = enabledValue(disabled, OFFICE_SHARE, settings.officeTargetPercent());
        Set<String> triggers = calendar.mode() == Mode.OFF ? Set.of() : profile.getRestTriggerShiftIds().stream()
                .map(String::valueOf).collect(Collectors.toUnmodifiableSet());
        return new RuleProfile(profile.getId().toString(), disabled.contains(STAFFING) ? Map.of() : Map.of(
                DayType.WEEKDAY, minimums(settings.weekdayDay(), settings.weekdayNight()),
                DayType.WEEKEND, minimums(settings.weekendDay(), settings.weekendNight()),
                DayType.HOLIDAY, minimums(settings.holidayDay(), settings.holidayNight())),
                settings.holidayOverridesWeekend(),
                elapsedRest(enabledValue(disabled, ELAPSED_REST, settings.elapsedRestMinutes())),
                new CalendarRest(calendar, disabled.contains(CALENDAR_REST) ? 0 : value(settings.calendarRestDays()), triggers,
                        !disabled.contains(CALENDAR_REST) && settings.calendarRestBlocksStandby()
                                ? Set.of(Kind.WORK, Kind.STANDBY) : Set.of(Kind.WORK)),
                new RuleProfile.SundayRest(sunday, disabled.contains(SUNDAY_REST) ? 0 : value(settings.sundayRestMinimum()),
                        !disabled.contains(SUNDAY_REST) && settings.standbyPreventsSundayRest(),
                        !disabled.contains(SUNDAY_REST) && settings.vacationCountsAsSundayRest()),
                disabled.contains(OFFICE_STAFFING) ? Map.of() : Map.of(DayType.WEEKDAY, value(settings.weekdayOffice()),
                        DayType.WEEKEND, value(settings.weekendOffice()),
                        DayType.HOLIDAY, value(settings.holidayOffice())), standbyCoverage(profile, disabled),
                minutes(standbyLimit),
                workdayHours == null ? null : new RuleProfile.MonthlyWork(
                        workdayHours * 60, value(settings.monthlyWorkShortfallHours()) * 60,
                        value(settings.monthlyWorkExcessHours()) * 60),
                new RuleProfile.ShiftLimits(minutes(enabledValue(disabled, MAXIMUM_SHIFT_LENGTH, settings.maximumShiftHours())),
                        minutes(enabledValue(disabled, CONSECUTIVE_REST, settings.consecutiveRestMinimumHours())),
                        disabled.contains(MONTHLY_SHIFT_LIMITS) ? Map.of() : monthlyShiftLimits(profile)),
                officeTarget == null ? null : new RuleProfile.OfficeShare(officeTarget, value(settings.officeTolerancePoints())),
                new RuleProfile.WorkloadBalance(value(enabledValue(disabled, MONTHLY_WORK_BALANCE, settings.workBalanceHoursWeight())),
                        value(enabledValue(disabled, MONTHLY_WORK_BALANCE, settings.workBalanceShiftWeight())),
                        disabled.contains(WEEKEND_BALANCE) ? null : weekendBalance(settings),
                        value(enabledValue(disabled, STANDBY_BALANCE, settings.standbyBalanceHoursWeight()))),
                weeklyLimits(settings, disabled), disabled.contains(SKILL_COVERAGE) ? Map.of() : skillMinimums(profile, skills),
                disabled.contains(WEEKLY_REST) ? null : restDays(settings));
    }

    private static Integer enabledValue(Set<PlanningRuleGroup> disabled, PlanningRuleGroup group, Integer amount) {
        return disabled.contains(group) ? null : amount;
    }

    private static RuleProfile.ElapsedRest elapsedRest(Integer minutes) {
        var policy = new Policy(minutes == null ? Mode.OFF : Mode.REQUIRED, 0);
        return new RuleProfile.ElapsedRest(policy, value(minutes), Set.of(Kind.WORK));
    }

    private static Map<String, Integer> monthlyShiftLimits(TeamRuleProfile profile) {
        var limits = profile.getMonthlyShiftLimits();
        return limits.keySet().stream().collect(Collectors.toUnmodifiableMap(String::valueOf, limits::get));
    }

    private static Map<String, RuleProfile.SkillMinimum> skillMinimums(TeamRuleProfile profile, List<Skill> skills) {
        var minimums = profile.getSkillMinimums();
        if (minimums.size() != skills.size()) {
            throw new IllegalArgumentException("A profilban megadott egyik készség már nem létezik. Ellenőrizd a profil készségminimumait.");
        }
        return skills.stream().collect(Collectors.toUnmodifiableMap(Skill::getName, skill -> {
            var setting = minimums.get(skill.getId());
            return new RuleProfile.SkillMinimum(setting.daily(), setting.day(), setting.night());
        }));
    }

    private static RuleProfile.RestDays restDays(PlanningRules settings) {
        int weekly = value(settings.minimumRestDaysPerWeek());
        int monthly = value(settings.minimumRestDaysPerMonth());
        return !settings.countsRestDays() || weekly == 0 && monthly == 0 ? null : new RuleProfile.RestDays(weekly, monthly,
                settings.standbyCountsAsRestDay(), settings.vacationCountsAsRestDay());
    }

    private static RuleProfile.WeeklyLimits weeklyLimits(PlanningRules settings, Set<PlanningRuleGroup> disabled) {
        Integer work = positiveMinutes(enabledValue(disabled, WEEKLY_WORK_HOURS, settings.averageWeeklyWorkHours()));
        boolean continuousRest = !disabled.contains(WEEKLY_REST) && !settings.countsRestDays();
        Integer minimumRest = continuousRest ? positiveMinutes(settings.minimumWeeklyRestHours()) : null;
        Integer averageRest = continuousRest ? positiveMinutes(settings.averageWeeklyRestHours()) : null;
        Integer elevated = positiveMinutes(enabledValue(disabled, WEEKLY_WORK_HOURS, settings.elevatedAverageWeeklyWorkHours()));
        return work == null && minimumRest == null && averageRest == null ? null : new RuleProfile.WeeklyLimits(
                settings.weeklyReferenceMonths(), work, minimumRest, averageRest,
                !disabled.contains(WEEKLY_REST) && settings.standbyInterruptsWeeklyRest(), settings.weeklyAnchor(), elevated);
    }

    private static Integer positiveMinutes(Integer hours) {
        return value(hours) > 0 ? minutes(hours) : null;
    }

    private static RuleProfile.WeekendBalance weekendBalance(PlanningRules settings) {
        int hours = value(settings.weekendBalanceHoursWeight());
        int shifts = value(settings.weekendBalanceShiftWeight());
        return hours == 0 && shifts == 0 ? null : new RuleProfile.WeekendBalance(
                settings.weekendBalanceMonths(), hours, shifts);
    }

    private static Map<DayType, RuleProfile.StandbyCoverage> standbyCoverage(TeamRuleProfile profile,
                                                                          Set<PlanningRuleGroup> disabled) {
        var settings = profile.getRules();
        Map<DayType, RuleProfile.StandbyCoverage> coverage = new EnumMap<>(DayType.class);
        if (!disabled.contains(WEEKDAY_STANDBY)) addStandby(coverage, DayType.WEEKDAY, settings.weekdayStandbyDay(), settings.weekdayStandbyNight(),
                profile.getWeekdayStandbyShiftIds());
        if (!disabled.contains(WEEKEND_STANDBY)) addStandby(coverage, DayType.WEEKEND, settings.weekendStandbyDay(), settings.weekendStandbyNight(),
                profile.getWeekendStandbyShiftIds());
        if (!disabled.contains(HOLIDAY_STANDBY)) addStandby(coverage, DayType.HOLIDAY, settings.holidayStandbyDay(), settings.holidayStandbyNight(),
                profile.getHolidayStandbyShiftIds());
        return coverage;
    }

    private static void addStandby(Map<DayType, RuleProfile.StandbyCoverage> coverage, DayType type,
                                   Integer day, Integer night, Set<Long> ids) {
        if (!ids.isEmpty() || value(day) > 0 || value(night) > 0) {
            coverage.put(type, new RuleProfile.StandbyCoverage(minimums(day, night),
                    ids.stream().map(String::valueOf).collect(Collectors.toUnmodifiableSet())));
        }
    }

    static ShiftType shift(com.pufi.scheduler.ShiftType source) {
        String id = source.getId().toString();
        if (ScheduleEntry.isRestCode(source.getCode())) {
            Kind kind = "-".equals(source.getCode().trim()) ? Kind.UNAVAILABLE : Kind.VACATION;
            int creditedMinutes = kind == Kind.VACATION ? (int) Math.round(source.getHours() * 60) : 0;
            return new ShiftType(id, kind, null, null, 0, creditedMinutes, 0, Location.NONE, Set.of());
        }
        ShiftPlanningDetails details = source.getPlanningDetails();
        if (details == null || details.startTime() == null || details.endTime() == null) {
            throw new IllegalArgumentException("A műszak időpontja hiányzik: " + source.getCode());
        }
        Set<Period> coverage = EnumSet.noneOf(Period.class);
        if (Boolean.TRUE.equals(details.countsTowardDayStaffing())) coverage.add(Period.DAY);
        if (Boolean.TRUE.equals(details.countsTowardNightStaffing())) coverage.add(Period.NIGHT);
        boolean standby = source.isStandby();
        Double hours = standby ? details.standbyHours() : details.creditedWorkHours();
        if (hours == null || !Double.isFinite(hours) || hours < 0 || hours > Integer.MAX_VALUE / 60.0) {
            throw new IllegalArgumentException("A tervezési óraszám hiányzik vagy érvénytelen: " + source.getCode());
        }
        int minutes = (int) Math.round(hours * 60);
        return new ShiftType(id, standby ? Kind.STANDBY : Kind.WORK, details.startTime(), details.endTime(),
                Boolean.TRUE.equals(details.endsNextDay()) ? 1 : 0, standby ? 0 : minutes, standby ? minutes : 0,
                standby ? Location.NONE : source.isHomeOffice() ? Location.HOME : Location.OFFICE, coverage);
    }

    private static Map<Period, Integer> minimums(Integer day, Integer night) {
        return Map.of(Period.DAY, value(day), Period.NIGHT, value(night));
    }

    private static Integer minutes(Integer hours) {
        return hours == null ? null : hours * 60;
    }

    private static int value(Integer amount) {
        return amount == null ? 0 : amount;
    }

    private static Policy policy(PlanningRules.Mode mode, Integer weight) {
        return new Policy(Mode.valueOf(mode.name()), mode == PlanningRules.Mode.PREFERRED ? weight : 0);
    }
}
