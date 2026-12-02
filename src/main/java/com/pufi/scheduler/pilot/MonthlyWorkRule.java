package com.pufi.scheduler.pilot;

import com.google.ortools.sat.LinearExpr;
import com.pufi.scheduler.pilot.CpSatPlanner.ConflictRule;
import java.time.YearMonth;

final class MonthlyWorkRule implements SolverRule {

    @Override
    public void addTo(PlanningModel schedule) {
        var rule = schedule.problem.profile().monthlyWork();
        if (rule == null) return;

        long target = schedule.dates.stream().filter(schedule.problem::isWorkday).count() * rule.workdayMinutes();
        long lower = Math.max(0, target - rule.shortfallMinutes());
        long upper = target + rule.excessMinutes();
        for (var employee : schedule.problem.employees()) {
            var minutes = LinearExpr.newBuilder();
            schedule.choices().stream()
                    .filter(choice -> employee.id().equals(choice.placement().employeeId())
                            && schedule.problem.month().equals(YearMonth.from(choice.date()))
                            && (choice.shift().kind() == ShiftType.Kind.WORK
                            || choice.shift().kind() == ShiftType.Kind.VACATION))
                    .forEach(choice -> minutes.addTerm(choice.selected(), choice.shift().creditedMinutes()));
            schedule.guard(ConflictRule.MONTHLY_WORK, schedule.model.addGreaterOrEqual(minutes, lower));
            schedule.guard(ConflictRule.MONTHLY_WORK, schedule.model.addLessOrEqual(minutes, upper));

            var deviation = schedule.model.newIntVar(0, Math.max(target - lower, upper - target), "monthly_work_deviation");
            schedule.guard(ConflictRule.MONTHLY_WORK, schedule.model.addLessOrEqual(
                    LinearExpr.newBuilder().addTerm(minutes, 1).addTerm(deviation, -1), target));
            schedule.guard(ConflictRule.MONTHLY_WORK, schedule.model.addGreaterOrEqual(
                    LinearExpr.newBuilder().addTerm(minutes, 1).addTerm(deviation, 1), target));
            schedule.addPenalty(deviation, 1);
        }
    }
}
