package com.pufi.scheduler.pilot;

import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.Literal;
import com.pufi.scheduler.pilot.CpSatPlanner.ConflictRule;
import com.pufi.scheduler.pilot.CpSatPlanner.Coverage;
import com.pufi.scheduler.pilot.PlanningModel.Choice;
import com.pufi.scheduler.pilot.RuleProfile.DayType;
import com.pufi.scheduler.pilot.ShiftType.Period;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Set;
import java.util.TreeMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;

final class StaffingRule implements SolverRule {

    @Override
    public void addTo(PlanningModel schedule) {
        var skillRules = new TreeMap<>(schedule.problem.profile().skillMinimums());
        var skillsByEmployee = schedule.problem.employees().stream()
                .collect(Collectors.toMap(PlanningProblem.Employee::id, PlanningProblem.Employee::skills));
        for (LocalDate date : schedule.dates) {
            DayType dayType = schedule.problem.dayType(date);
            var profile = schedule.problem.profile();
            var minimums = profile.staffingMinimums().getOrDefault(dayType, Map.of());
            var standby = profile.standbyCoverage().get(dayType);
            for (Period period : Period.values()) {
                requireStaffing(schedule, date, period == Period.DAY ? Coverage.DAY : Coverage.NIGHT,
                        minimums.getOrDefault(period, 0), choice -> choice.shift().coverage().contains(period), null);
                if (standby != null) {
                    requireStaffing(schedule, date, period == Period.DAY ? Coverage.STANDBY_DAY : Coverage.STANDBY_NIGHT,
                            standby.minimums().getOrDefault(period, 0), choice -> choice.standby()
                                    && standby.shiftCodes().contains(choice.shift().code())
                                    && choice.shift().coverage().contains(period), null);
                }
            }
            requireStaffing(schedule, date, Coverage.OFFICE, profile.officeMinimums().getOrDefault(dayType, 0),
                    choice -> choice.shift().kind() == ShiftType.Kind.WORK
                            && choice.shift().location() == ShiftType.Location.OFFICE, null);
            skillRules.forEach((skill, minimum) -> {
                Predicate<Choice> skilledWork = choice -> choice.shift().kind() == ShiftType.Kind.WORK
                        && skillsByEmployee.getOrDefault(choice.placement().employeeId(), Set.of()).contains(skill);
                requireStaffing(schedule, date, Coverage.SKILL, minimum.daily(), skilledWork, skill);
                requireStaffing(schedule, date, Coverage.SKILL_DAY, minimum.day(),
                        skilledWork.and(choice -> choice.shift().coverage().contains(Period.DAY)), skill);
                requireStaffing(schedule, date, Coverage.SKILL_NIGHT, minimum.night(),
                        skilledWork.and(choice -> choice.shift().coverage().contains(Period.NIGHT)), skill);
            });
        }
    }

    private void requireStaffing(PlanningModel schedule, LocalDate date, Coverage coverage, int minimum,
                                 Predicate<Choice> countsTowardMinimum, String skill) {
        if (minimum == 0) return;
        Map<String, List<PlanningModel.Choice>> byEmployee = schedule.choices().stream()
                .filter(choice -> choice.date().equals(date) && countsTowardMinimum.test(choice))
                .collect(Collectors.groupingBy(choice -> choice.placement().employeeId()));
        schedule.checkStaffingAvailability(date, coverage, minimum, byEmployee, skill);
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
        var rule = switch (coverage) {
            case DAY, NIGHT -> ConflictRule.STAFFING;
            case OFFICE -> ConflictRule.OFFICE_STAFFING;
            case STANDBY_DAY, STANDBY_NIGHT -> ConflictRule.STANDBY_STAFFING;
            case SKILL, SKILL_DAY, SKILL_NIGHT -> ConflictRule.SKILL_COVERAGE;
        };
        schedule.guard(rule, schedule.model.addGreaterOrEqual(LinearExpr.sum(covering.toArray(Literal[]::new)), minimum));
    }

}
