package com.pufi.scheduler.pilot;

import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.Literal;
import com.pufi.scheduler.pilot.RuleProfile.DayType;
import java.time.DayOfWeek;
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
            DayType dayType = dayType(schedule.problem, date);
            var profile = schedule.problem.profile();
            profile.staffingMinimums().getOrDefault(dayType, Map.of()).forEach((period, minimum) ->
                    requireStaffing(schedule, date, minimum, shift -> shift.coverage().contains(period)));
            requireStaffing(schedule, date, profile.officeMinimums().getOrDefault(dayType, 0),
                    shift -> shift.kind() == ShiftType.Kind.WORK && shift.location() == ShiftType.Location.OFFICE);
        }
    }

    private void requireStaffing(PlanningModel schedule, LocalDate date, int minimum,
                                 Predicate<ShiftType> countsTowardMinimum) {
        if (minimum == 0) return;
        Map<String, List<PlanningModel.Choice>> byEmployee = schedule.choices().stream()
                .filter(choice -> choice.date().equals(date) && countsTowardMinimum.test(choice.shift()))
                .collect(Collectors.groupingBy(choice -> choice.placement().employeeId()));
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

    private DayType dayType(PlanningProblem problem, LocalDate date) {
        boolean weekend = !problem.workingDays().contains(date)
                && (date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY);
        if (problem.holidays().contains(date) && (!weekend || problem.profile().holidayOverridesWeekend())) {
            return DayType.HOLIDAY;
        }
        return weekend ? DayType.WEEKEND : DayType.WEEKDAY;
    }
}
