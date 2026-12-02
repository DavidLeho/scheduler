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
            schedule.choices().stream()
                    .filter(choice -> choice.standby() && employee.id().equals(choice.placement().employeeId())
                            && schedule.problem.month().equals(YearMonth.from(choice.date())))
                    .forEach(choice -> minutes.addTerm(choice.selected(), choice.shift().standbyMinutes()));
            schedule.model.addLessOrEqual(minutes, limit);
        }
    }
}
