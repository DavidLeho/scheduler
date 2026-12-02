package com.pufi.scheduler.pilot;

import com.google.ortools.sat.IntVar;
import com.google.ortools.sat.LinearExpr;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

final class WorkloadBalanceRule implements SolverRule {

    @Override
    public void addTo(PlanningModel schedule) {
        var balance = schedule.problem.profile().workloadBalance();
        if (balance == null || schedule.problem.employees().size() < 2) return;

        var byEmployee = schedule.choices().stream()
                .filter(choice -> choice.shift().kind() == ShiftType.Kind.WORK && schedule.dates.contains(choice.date()))
                .collect(Collectors.groupingBy(choice -> choice.placement().employeeId()));
        int days = schedule.dates.size();
        if (balance.hoursWeight() > 0) {
            long maxMinutes = schedule.problem.shiftTypes().stream().filter(shift -> shift.kind() == ShiftType.Kind.WORK)
                    .mapToInt(ShiftType::creditedMinutes).max().orElse(0);
            addMonthlySpread(schedule, byEmployee, days * maxMinutes, balance.hoursWeight(), ShiftType::creditedMinutes);
        }
        if (balance.shiftsWeight() > 0) {
            addMonthlySpread(schedule, byEmployee, days, balance.shiftsWeight(), shift -> 1);
        }
    }

    private void addMonthlySpread(PlanningModel schedule,
                                  java.util.Map<String, List<PlanningModel.Choice>> byEmployee,
                                  long bound, int weight, ToIntFunction<ShiftType> units) {
        List<IntVar> totals = new ArrayList<>();
        for (var employee : schedule.problem.employees()) {
            var expression = LinearExpr.newBuilder();
            for (var choice : byEmployee.getOrDefault(employee.id(), List.of())) {
                expression.addTerm(choice.selected(), units.applyAsInt(choice.shift()));
            }
            var total = schedule.model.newIntVar(0, bound, "monthly_workload");
            schedule.model.addEquality(total, expression);
            totals.add(total);
        }
        addSpread(schedule, totals, bound, weight);
    }

    static void addSpread(PlanningModel schedule, List<IntVar> totals, long bound, int weight) {
        var minimum = schedule.model.newIntVar(0, bound, "minimum_workload");
        var maximum = schedule.model.newIntVar(0, bound, "maximum_workload");
        schedule.model.addMinEquality(minimum, totals);
        schedule.model.addMaxEquality(maximum, totals);
        var spread = schedule.model.newIntVar(0, bound, "workload_spread");
        schedule.model.addEquality(spread, LinearExpr.newBuilder().addTerm(maximum, 1).addTerm(minimum, -1));
        schedule.addTieBreaker(spread, weight, bound);
    }
}
