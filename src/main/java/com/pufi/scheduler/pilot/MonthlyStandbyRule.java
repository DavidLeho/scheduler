package com.pufi.scheduler.pilot;

import com.google.ortools.sat.LinearExpr;
import java.time.YearMonth;

final class MonthlyStandbyRule implements SolverRule {

    @Override
    public void addTo(PlanningModel schedule) {
        Integer limit = schedule.problem.profile().monthlyStandbyLimitMinutes();
        if (limit == null) return;

        for (var employee : schedule.problem.employees()) {
            var minutes = LinearExpr.newBuilder();
            var choices = schedule.choices().stream()
                    .filter(choice -> choice.standby() && employee.id().equals(choice.placement().employeeId())
                            && schedule.problem.month().equals(YearMonth.from(choice.date()))).toList();
            long fixedMinutes = 0;
            for (var choice : choices) {
                int duration = choice.shift().standbyMinutes();
                minutes.addTerm(choice.selected(), duration);
                if (schedule.problem.fixed().contains(choice.placement())) fixedMinutes += duration;
            }
            schedule.checkFixedLimit(CpSatPlanner.FixedLimitType.STANDBY_MINUTES, employee.id(), null, fixedMinutes, limit);
            schedule.guard(CpSatPlanner.ConflictRule.MONTHLY_STANDBY, schedule.model.addLessOrEqual(minutes, limit));
        }
    }
}
