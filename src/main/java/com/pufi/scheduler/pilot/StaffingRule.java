package com.pufi.scheduler.pilot;

import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.Literal;
import com.pufi.scheduler.pilot.CpSatPlanner.Coverage;
import com.pufi.scheduler.pilot.RuleProfile.DayType;
import com.pufi.scheduler.pilot.ShiftType.Period;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;

final class StaffingRule implements SolverRule {

    @Override
    public void addTo(PlanningModel schedule) {
        for (LocalDate date : schedule.dates) {
            DayType dayType = schedule.problem.dayType(date);
            var profile = schedule.problem.profile();
            var minimums = profile.staffingMinimums().getOrDefault(dayType, Map.of());
            var standby = profile.standbyCoverage().get(dayType);
            for (Period period : Period.values()) {
                requireStaffing(schedule, date, period == Period.DAY ? Coverage.DAY : Coverage.NIGHT,
                        minimums.getOrDefault(period, 0), shift -> shift.coverage().contains(period));
                if (standby != null) {
                    requireStaffing(schedule, date, period == Period.DAY ? Coverage.STANDBY_DAY : Coverage.STANDBY_NIGHT,
                            standby.minimums().getOrDefault(period, 0), shift -> shift.kind() == ShiftType.Kind.STANDBY
                                    && standby.shiftCodes().contains(shift.code()) && shift.coverage().contains(period));
                }
            }
            requireStaffing(schedule, date, Coverage.OFFICE, profile.officeMinimums().getOrDefault(dayType, 0),
                    shift -> shift.kind() == ShiftType.Kind.WORK && shift.location() == ShiftType.Location.OFFICE);
        }
    }

    private void requireStaffing(PlanningModel schedule, LocalDate date, Coverage coverage, int minimum,
                                 Predicate<ShiftType> countsTowardMinimum) {
        if (minimum == 0) return;
        Map<String, List<PlanningModel.Choice>> byEmployee = schedule.choices().stream()
                .filter(choice -> choice.date().equals(date) && countsTowardMinimum.test(choice.shift()))
                .collect(Collectors.groupingBy(choice -> choice.placement().employeeId()));
        schedule.checkStaffingAvailability(date, coverage, minimum, byEmployee);
        List<Literal> covering = new ArrayList<>();
        for (List<PlanningModel.Choice> employeeChoices : byEmployee.values()) {
            if (employeeChoices.size() == 1) {
                covering.add(employeeChoices.getFirst().selected());
            } else {
                // Multiple matching assignments still represent one employee.
                var present = schedule.model.newBoolVar("staff_present");
                schedule.model.addMaxEquality(present,
                        employeeChoices.stream().map(PlanningModel.Choice::selected).toList());
                covering.add(present);
            }
        }
        schedule.model.addGreaterOrEqual(LinearExpr.sum(covering.toArray(Literal[]::new)), minimum);
    }

}
