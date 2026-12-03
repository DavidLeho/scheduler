package com.pufi.scheduler.pilot;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public record PlanningProblem(YearMonth month, ZoneId zone, RuleProfile profile, List<Employee> employees,
                              List<ShiftType> shiftTypes, Set<LocalDate> holidays, Set<LocalDate> workingDays,
                              Set<Placement> fixed, Set<Placement> history, Set<Placement> prohibited) {

    public PlanningProblem(YearMonth month, ZoneId zone, RuleProfile profile, List<Employee> employees,
                           List<ShiftType> shiftTypes, Set<LocalDate> holidays, Set<LocalDate> workingDays,
                           Set<Placement> fixed, Set<Placement> history) {
        this(month, zone, profile, employees, shiftTypes, holidays, workingDays, fixed, history, Set.of());
    }

    public PlanningProblem(YearMonth month, ZoneId zone, RuleProfile profile, List<Employee> employees,
                           List<ShiftType> shiftTypes, Set<LocalDate> holidays, Set<LocalDate> workingDays,
                           Set<Placement> fixed) {
        this(month, zone, profile, employees, shiftTypes, holidays, workingDays, fixed, Set.of());
    }

    public PlanningProblem(YearMonth month, ZoneId zone, RuleProfile profile, List<Employee> employees,
                           List<ShiftType> shiftTypes, Set<LocalDate> holidays, Set<Placement> fixed) {
        this(month, zone, profile, employees, shiftTypes, holidays, Set.of(), fixed);
    }

    public PlanningProblem {
        Objects.requireNonNull(month);
        Objects.requireNonNull(zone);
        Objects.requireNonNull(profile);
        employees = List.copyOf(employees);
        shiftTypes = List.copyOf(shiftTypes);
        holidays = Set.copyOf(holidays);
        workingDays = Set.copyOf(workingDays);
        fixed = Set.copyOf(fixed);
        history = Set.copyOf(history);
        prohibited = Set.copyOf(prohibited);
    }

    boolean isWorkday(LocalDate date) {
        return !holidays.contains(date) && (workingDays.contains(date)
                || date.getDayOfWeek().getValue() <= DayOfWeek.FRIDAY.getValue());
    }

    RuleProfile.DayType dayType(LocalDate date) {
        boolean weekend = !workingDays.contains(date)
                && (date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY);
        if (holidays.contains(date) && (!weekend || profile.holidayOverridesWeekend())) {
            return RuleProfile.DayType.HOLIDAY;
        }
        return weekend ? RuleProfile.DayType.WEEKEND : RuleProfile.DayType.WEEKDAY;
    }

    public record Employee(String id, Set<String> eligibleShiftCodes, boolean standbyEligible, Set<String> skills,
                           Boolean elevatedWeeklyHoursAllowed) {
        public Employee(String id, Set<String> eligibleShiftCodes, boolean standbyEligible, Set<String> skills) {
            this(id, eligibleShiftCodes, standbyEligible, skills, false);
        }

        public Employee(String id, Set<String> eligibleShiftCodes, boolean standbyEligible) {
            this(id, eligibleShiftCodes, standbyEligible, Set.of());
        }

        public Employee {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("Employee ID is required");
            eligibleShiftCodes = Set.copyOf(eligibleShiftCodes);
            skills = skills == null ? Set.of() : Set.copyOf(skills);
            elevatedWeeklyHoursAllowed = Boolean.TRUE.equals(elevatedWeeklyHoursAllowed);
        }

        boolean canWork(ShiftType shift) {
            return eligibleShiftCodes.contains(shift.code())
                    && (shift.kind() != ShiftType.Kind.STANDBY || standbyEligible);
        }
    }

    public record Placement(String employeeId, LocalDate date, String shiftCode) {
        public Placement {
            Objects.requireNonNull(employeeId);
            Objects.requireNonNull(date);
            Objects.requireNonNull(shiftCode);
        }
    }
}
