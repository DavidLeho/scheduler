package com.pufi.scheduler.pilot;

import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public record RuleProfile(String id, Map<DayType, Map<ShiftType.Period, Integer>> staffingMinimums,
                          boolean holidayOverridesWeekend, ElapsedRest elapsedRest, CalendarRest calendarRest,
                          SundayRest sundayRest, Map<DayType, Integer> officeMinimums,
                          Map<DayType, StandbyCoverage> standbyCoverage, Integer monthlyStandbyLimitMinutes,
                          MonthlyWork monthlyWork, ShiftLimits shiftLimits, OfficeShare officeShare, WorkloadBalance workloadBalance, WeeklyLimits weeklyLimits,
                          Map<String, SkillMinimum> skillMinimums, RestDays restDays) {

    public RuleProfile(String id, Map<DayType, Map<ShiftType.Period, Integer>> staffingMinimums,
                       boolean holidayOverridesWeekend, ElapsedRest elapsedRest, CalendarRest calendarRest,
                       SundayRest sundayRest, Map<DayType, Integer> officeMinimums,
                       Map<DayType, StandbyCoverage> standbyCoverage, Integer monthlyStandbyLimitMinutes,
                       MonthlyWork monthlyWork, ShiftLimits shiftLimits, OfficeShare officeShare,
                       WorkloadBalance workloadBalance, WeeklyLimits weeklyLimits, Map<String, SkillMinimum> skillMinimums) {
        this(id, staffingMinimums, holidayOverridesWeekend, elapsedRest, calendarRest, sundayRest, officeMinimums,
                standbyCoverage, monthlyStandbyLimitMinutes, monthlyWork, shiftLimits, officeShare, workloadBalance,
                weeklyLimits, skillMinimums, null);
    }

    public RuleProfile(String id, Map<DayType, Map<ShiftType.Period, Integer>> staffingMinimums,
                       boolean holidayOverridesWeekend, ElapsedRest elapsedRest, CalendarRest calendarRest,
                       SundayRest sundayRest, Map<DayType, Integer> officeMinimums,
                       Map<DayType, StandbyCoverage> standbyCoverage, Integer monthlyStandbyLimitMinutes,
                       MonthlyWork monthlyWork, ShiftLimits shiftLimits, OfficeShare officeShare,
                       WorkloadBalance workloadBalance, WeeklyLimits weeklyLimits) {
        this(id, staffingMinimums, holidayOverridesWeekend, elapsedRest, calendarRest, sundayRest, officeMinimums,
                standbyCoverage, monthlyStandbyLimitMinutes, monthlyWork, shiftLimits, officeShare, workloadBalance,
                weeklyLimits, Map.of());
    }

    public RuleProfile(String id, Map<DayType, Map<ShiftType.Period, Integer>> staffingMinimums,
                       boolean holidayOverridesWeekend, ElapsedRest elapsedRest, CalendarRest calendarRest,
                       SundayRest sundayRest, Map<DayType, Integer> officeMinimums,
                       Map<DayType, StandbyCoverage> standbyCoverage, Integer monthlyStandbyLimitMinutes,
                       MonthlyWork monthlyWork, ShiftLimits shiftLimits, OfficeShare officeShare,
                       WorkloadBalance workloadBalance) {
        this(id, staffingMinimums, holidayOverridesWeekend, elapsedRest, calendarRest, sundayRest, officeMinimums,
                standbyCoverage, monthlyStandbyLimitMinutes, monthlyWork, shiftLimits, officeShare, workloadBalance, null);
    }

    public RuleProfile(String id, Map<DayType, Map<ShiftType.Period, Integer>> staffingMinimums,
                       boolean holidayOverridesWeekend, ElapsedRest elapsedRest, CalendarRest calendarRest,
                       SundayRest sundayRest, Map<DayType, Integer> officeMinimums,
                       Map<DayType, StandbyCoverage> standbyCoverage, Integer monthlyStandbyLimitMinutes,
                       MonthlyWork monthlyWork, ShiftLimits shiftLimits, OfficeShare officeShare) {
        this(id, staffingMinimums, holidayOverridesWeekend, elapsedRest, calendarRest, sundayRest, officeMinimums,
                standbyCoverage, monthlyStandbyLimitMinutes, monthlyWork, shiftLimits, officeShare, null);
    }

    public RuleProfile(String id, Map<DayType, Map<ShiftType.Period, Integer>> staffingMinimums,
                       boolean holidayOverridesWeekend, ElapsedRest elapsedRest, CalendarRest calendarRest,
                       SundayRest sundayRest, Map<DayType, Integer> officeMinimums,
                       Map<DayType, StandbyCoverage> standbyCoverage, Integer monthlyStandbyLimitMinutes,
                       MonthlyWork monthlyWork, ShiftLimits shiftLimits) {
        this(id, staffingMinimums, holidayOverridesWeekend, elapsedRest, calendarRest, sundayRest, officeMinimums,
                standbyCoverage, monthlyStandbyLimitMinutes, monthlyWork, shiftLimits, null);
    }

    public RuleProfile(String id, Map<DayType, Map<ShiftType.Period, Integer>> staffingMinimums,
                       boolean holidayOverridesWeekend, ElapsedRest elapsedRest, CalendarRest calendarRest,
                       SundayRest sundayRest, Map<DayType, Integer> officeMinimums,
                       Map<DayType, StandbyCoverage> standbyCoverage, Integer monthlyStandbyLimitMinutes,
                       MonthlyWork monthlyWork) {
        this(id, staffingMinimums, holidayOverridesWeekend, elapsedRest, calendarRest, sundayRest, officeMinimums,
                standbyCoverage, monthlyStandbyLimitMinutes, monthlyWork, new ShiftLimits(null, null));
    }

    public RuleProfile(String id, Map<DayType, Map<ShiftType.Period, Integer>> staffingMinimums,
                       boolean holidayOverridesWeekend, ElapsedRest elapsedRest, CalendarRest calendarRest,
                       SundayRest sundayRest, Map<DayType, Integer> officeMinimums,
                       Map<DayType, StandbyCoverage> standbyCoverage, Integer monthlyStandbyLimitMinutes) {
        this(id, staffingMinimums, holidayOverridesWeekend, elapsedRest, calendarRest, sundayRest, officeMinimums,
                standbyCoverage, monthlyStandbyLimitMinutes, null);
    }

    public RuleProfile(String id, Map<DayType, Map<ShiftType.Period, Integer>> staffingMinimums,
                       boolean holidayOverridesWeekend, ElapsedRest elapsedRest, CalendarRest calendarRest,
                       SundayRest sundayRest, Map<DayType, Integer> officeMinimums,
                       Map<DayType, StandbyCoverage> standbyCoverage) {
        this(id, staffingMinimums, holidayOverridesWeekend, elapsedRest, calendarRest, sundayRest, officeMinimums,
                standbyCoverage, null);
    }

    public RuleProfile(String id, Map<DayType, Map<ShiftType.Period, Integer>> staffingMinimums,
                       boolean holidayOverridesWeekend, ElapsedRest elapsedRest, CalendarRest calendarRest,
                       SundayRest sundayRest, Map<DayType, Integer> officeMinimums) {
        this(id, staffingMinimums, holidayOverridesWeekend, elapsedRest, calendarRest, sundayRest, officeMinimums, Map.of());
    }

    public RuleProfile(String id, Map<DayType, Map<ShiftType.Period, Integer>> staffingMinimums,
                       boolean holidayOverridesWeekend, ElapsedRest elapsedRest, CalendarRest calendarRest,
                       SundayRest sundayRest) {
        this(id, staffingMinimums, holidayOverridesWeekend, elapsedRest, calendarRest, sundayRest, Map.of());
    }

    public RuleProfile {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Profile ID is required");
        staffingMinimums = staffingMinimums.entrySet().stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                Map.Entry::getKey, entry -> Map.copyOf(entry.getValue())));
        if (staffingMinimums.values().stream().flatMap(map -> map.values().stream()).anyMatch(value -> value < 0)) {
            throw new IllegalArgumentException("Staffing minimums cannot be negative");
        }
        // Older profile fixtures omit office settings.
        officeMinimums = officeMinimums == null ? Map.of() : Map.copyOf(officeMinimums);
        if (officeMinimums.values().stream().anyMatch(value -> value < 0)) {
            throw new IllegalArgumentException("Office minimums cannot be negative");
        }
        standbyCoverage = standbyCoverage == null ? Map.of() : Map.copyOf(standbyCoverage);
        if (monthlyStandbyLimitMinutes != null && monthlyStandbyLimitMinutes < 0) {
            throw new IllegalArgumentException("The monthly standby limit cannot be negative");
        }
        shiftLimits = shiftLimits == null ? new ShiftLimits(null, null) : shiftLimits;
        skillMinimums = skillMinimums == null ? Map.of() : Map.copyOf(skillMinimums);
        if (restDays != null && weeklyLimits != null && weeklyLimits.checksRest()) {
            throw new IllegalArgumentException("Rest-day counting and continuous weekly rest are mutually exclusive");
        }
        Objects.requireNonNull(elapsedRest);
        Objects.requireNonNull(calendarRest);
        Objects.requireNonNull(sundayRest);
    }

    public record RestDays(int weeklyMinimum, int monthlyMinimum, boolean standbyCountsAsRest, boolean vacationCountsAsRest) {
        public RestDays(int weeklyMinimum, boolean standbyCountsAsRest, boolean vacationCountsAsRest) {
            this(weeklyMinimum, 0, standbyCountsAsRest, vacationCountsAsRest);
        }

        public RestDays {
            if (weeklyMinimum < 0 || weeklyMinimum > 7 || monthlyMinimum < 0 || monthlyMinimum > 31) {
                throw new IllegalArgumentException("Invalid rest-day minimum");
            }
        }
    }

    public record SkillMinimum(int daily, int day, int night) {
        public SkillMinimum {
            if (daily < 0 || day < 0 || night < 0) throw new IllegalArgumentException("Invalid skill staffing minimum");
        }
    }

    public record WeeklyLimits(int months, Integer averageWorkMinutes, Integer minimumRestMinutes,
                               Integer averageRestMinutes, boolean standbyInterruptsRest, YearMonth anchor,
                               Integer elevatedAverageWorkMinutes) {
        public WeeklyLimits(int months, Integer averageWorkMinutes, Integer minimumRestMinutes,
                            Integer averageRestMinutes, boolean standbyInterruptsRest, YearMonth anchor) {
            this(months, averageWorkMinutes, minimumRestMinutes, averageRestMinutes, standbyInterruptsRest, anchor, null);
        }

        public WeeklyLimits(int months, Integer averageWorkMinutes, Integer minimumRestMinutes,
                            Integer averageRestMinutes, boolean standbyInterruptsRest) {
            this(months, averageWorkMinutes, minimumRestMinutes, averageRestMinutes, standbyInterruptsRest, null);
        }

        public YearMonth periodStart(YearMonth month) {
            if (anchor == null) return month.minusMonths(months - 1L);
            long offset = ChronoUnit.MONTHS.between(anchor, month);
            return offset < 0 ? null : anchor.plusMonths(offset / months * months);
        }
        public WeeklyLimits {
            if (months < 1 || months > 12 || !validWeeklyMinutes(averageWorkMinutes)
                    || !validWeeklyMinutes(minimumRestMinutes) || !validWeeklyMinutes(averageRestMinutes)
                    || !validWeeklyMinutes(elevatedAverageWorkMinutes)
                    || elevatedAverageWorkMinutes != null && (anchor == null || averageWorkMinutes == null
                            || elevatedAverageWorkMinutes <= averageWorkMinutes)) {
                throw new IllegalArgumentException("Invalid weekly limit or reference period");
            }
        }

        public Integer averageWorkLimit(boolean elevatedAllowed) {
            return elevatedAllowed && elevatedAverageWorkMinutes != null ? elevatedAverageWorkMinutes : averageWorkMinutes;
        }

        public boolean checksRest() {
            return minimumRestMinutes != null || averageRestMinutes != null;
        }

        private static boolean validWeeklyMinutes(Integer minutes) {
            return minutes == null || minutes > 0 && minutes <= 7 * 24 * 60;
        }
    }

    public record WorkloadBalance(int hoursWeight, int shiftsWeight, WeekendBalance weekend, int standbyHoursWeight) {
        public WorkloadBalance(int hoursWeight, int shiftsWeight, WeekendBalance weekend) {
            this(hoursWeight, shiftsWeight, weekend, 0);
        }

        public WorkloadBalance(int hoursWeight, int shiftsWeight) {
            this(hoursWeight, shiftsWeight, null);
        }

        public WorkloadBalance {
            if (hoursWeight < 0 || shiftsWeight < 0 || standbyHoursWeight < 0) {
                throw new IllegalArgumentException("Workload fairness weights cannot be negative");
            }
        }
    }

    public record WeekendBalance(int months, int hoursWeight, int shiftsWeight) {
        public WeekendBalance {
            if (months < 1 || months > 12 || hoursWeight < 0 || shiftsWeight < 0
                    || hoursWeight == 0 && shiftsWeight == 0) {
                throw new IllegalArgumentException("Invalid weekend balancing settings");
            }
        }
    }

    public record OfficeShare(int targetPercent, int tolerancePoints) {
        public OfficeShare {
            if (targetPercent < 1 || targetPercent > 100 || tolerancePoints < 0 || tolerancePoints > targetPercent) {
                throw new IllegalArgumentException("Invalid office target or tolerance");
            }
        }

        public int minimumPercent() {
            return targetPercent - tolerancePoints;
        }
    }

    public record ShiftLimits(Integer maximumMinutes, Integer consecutiveRestMinimumMinutes,
                              Map<String, Integer> monthlyCounts) {
        public ShiftLimits(Integer maximumMinutes, Integer consecutiveRestMinimumMinutes) {
            this(maximumMinutes, consecutiveRestMinimumMinutes, Map.of());
        }

        public ShiftLimits {
            monthlyCounts = monthlyCounts == null ? Map.of() : Map.copyOf(monthlyCounts);
            if (monthlyCounts.entrySet().stream().anyMatch(entry -> entry.getKey().isBlank()
                    || entry.getValue() < 0 || entry.getValue() > 31)) {
                throw new IllegalArgumentException("Invalid monthly shift count limit");
            }
            if (maximumMinutes != null && (maximumMinutes < 1 || maximumMinutes > 1440)
                    || consecutiveRestMinimumMinutes != null
                    && (consecutiveRestMinimumMinutes < 1 || consecutiveRestMinimumMinutes > 2880)) {
                throw new IllegalArgumentException("Invalid shift duration or consecutive rest restriction");
            }
        }

        public int contextDays() {
            if (consecutiveRestMinimumMinutes == null) return 0;
            // A violating triplet spans at most two shifts plus the configured rest minutes.
            return 3 + Math.ceilDiv(consecutiveRestMinimumMinutes, 1440);
        }
    }

    public record MonthlyWork(int workdayMinutes, int shortfallMinutes, int excessMinutes) {
        public MonthlyWork {
            if (workdayMinutes <= 0 || workdayMinutes > 1440 || shortfallMinutes < 0 || excessMinutes < 0) {
                throw new IllegalArgumentException("Invalid monthly work target or tolerance");
            }
        }
    }

    public record StandbyCoverage(Map<ShiftType.Period, Integer> minimums, Set<String> shiftCodes) {
        public StandbyCoverage {
            minimums = Map.copyOf(minimums);
            shiftCodes = Set.copyOf(shiftCodes);
            if (minimums.values().stream().anyMatch(value -> value < 0)
                    || shiftCodes.isEmpty() && minimums.values().stream().anyMatch(value -> value > 0)) {
                throw new IllegalArgumentException("Positive standby minimums require eligible shift types");
            }
        }
    }

    public enum DayType { WEEKDAY, WEEKEND, HOLIDAY }
    public enum Mode { OFF, REQUIRED, PREFERRED }

    public record Policy(Mode mode, int weight) {
        public Policy {
            Objects.requireNonNull(mode);
            if (mode == Mode.PREFERRED ? weight < 1 : weight != 0) {
                throw new IllegalArgumentException("Only a preference has a positive weight");
            }
        }
    }

    public record ElapsedRest(Policy policy, int minimumMinutes, Set<ShiftType.Kind> kinds) {
        public ElapsedRest {
            Objects.requireNonNull(policy);
            if (minimumMinutes < 0) throw new IllegalArgumentException("Rest cannot be negative");
            kinds = Set.copyOf(kinds);
        }
    }

    public record CalendarRest(Policy policy, int days, Set<String> triggerCodes, Set<ShiftType.Kind> blockedKinds) {
        public CalendarRest {
            Objects.requireNonNull(policy);
            if (days < 0) throw new IllegalArgumentException("Calendar rest cannot be negative");
            triggerCodes = Set.copyOf(triggerCodes);
            blockedKinds = Set.copyOf(blockedKinds);
        }
    }

    public record SundayRest(Policy policy, int minimum, boolean standbyPreventsRest, boolean vacationCountsAsRest) {
        public SundayRest {
            Objects.requireNonNull(policy);
            if (minimum < 0 || minimum > 5) throw new IllegalArgumentException("Sunday minimum must be 0–5");
        }
    }
}
