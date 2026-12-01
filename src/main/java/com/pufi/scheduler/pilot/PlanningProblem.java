package com.pufi.scheduler.pilot;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public record PlanningProblem(YearMonth month, ZoneId zone, RuleProfile profile, List<Employee> employees,
                              List<ShiftType> shiftTypes, Set<LocalDate> holidays, Set<LocalDate> workingDays,
                              Set<Placement> fixed) {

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
    }

    public record Employee(String id, Set<String> eligibleShiftCodes, boolean standbyEligible) {
        public Employee {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("Employee ID is required");
            eligibleShiftCodes = Set.copyOf(eligibleShiftCodes);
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
