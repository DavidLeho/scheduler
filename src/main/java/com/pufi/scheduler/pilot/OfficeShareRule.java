package com.pufi.scheduler.pilot;

import com.google.ortools.sat.LinearExpr;

final class OfficeShareRule implements SolverRule {

    @Override
    public void addTo(PlanningModel schedule) {
        var rule = schedule.problem.profile().officeShare();
        if (rule == null) return;

        for (var employee : schedule.problem.employees()) {
            var work = schedule.choices().stream()
                    .filter(choice -> employee.id().equals(choice.placement().employeeId())
                            && schedule.dates.contains(choice.date()) && choice.shift().kind() == ShiftType.Kind.WORK)
                    .toList();
            var minimum = LinearExpr.newBuilder();
            var target = LinearExpr.newBuilder();
            long bound = 0;
            for (var choice : work) {
                int credit = choice.shift().creditedMinutes();
                int share = choice.shift().location() == ShiftType.Location.OFFICE ? 100 : 0;
                minimum.addTerm(choice.selected(), (long) credit * (share - rule.minimumPercent()));
                target.addTerm(choice.selected(), (long) credit * (share - rule.targetPercent()));
                if (share == 0) bound += (long) credit * rule.targetPercent();
            }
            schedule.guard(CpSatPlanner.ConflictRule.OFFICE_SHARE, schedule.model.addGreaterOrEqual(minimum, 0));
            if (bound > 0) {
                var shortfall = schedule.model.newIntVar(0, bound, "office_share_shortfall");
                schedule.model.addGreaterOrEqual(target.addTerm(shortfall, 1), 0);
                schedule.addTieBreaker(shortfall, 1, bound);
            }
        }
    }
}
