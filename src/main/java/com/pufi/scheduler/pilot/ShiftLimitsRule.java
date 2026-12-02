package com.pufi.scheduler.pilot;

import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.Literal;
import com.pufi.scheduler.pilot.CpSatPlanner.ConflictRule;
import java.time.Duration;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

final class ShiftLimitsRule implements SolverRule {

    @Override
    public void addTo(PlanningModel schedule) {
        var limits = schedule.problem.profile().shiftLimits();
        if (!limits.monthlyCounts().isEmpty()) limitMonthlyCounts(schedule, limits.monthlyCounts());
        if (limits.maximumMinutes() == null && limits.consecutiveRestMinimumMinutes() == null) return;

        for (var employee : schedule.problem.employees()) {
            var work = schedule.choices().stream()
                    .filter(choice -> choice.shift().kind() == ShiftType.Kind.WORK
                            && employee.id().equals(choice.placement().employeeId()))
                    .sorted(Comparator.comparing(PlanningModel.Choice::start)).toList();
            if (limits.maximumMinutes() != null) {
                for (var choice : work) {
                    var shift = choice.shift();
                    long minutes = Duration.between(choice.date().atTime(shift.start()),
                            choice.date().plusDays(shift.endDayOffset()).atTime(shift.end())).toMinutes();
                    if (inMonth(schedule, choice) && minutes > limits.maximumMinutes()) {
                        schedule.guard(ConflictRule.MAXIMUM_SHIFT_DURATION, schedule.model.addEquality(choice.selected(), 0));
                    }
                }
            }
            if (limits.consecutiveRestMinimumMinutes() != null) {
                limitTriplets(schedule, work, Duration.ofMinutes(limits.consecutiveRestMinimumMinutes()));
            }
        }
    }

    private void limitMonthlyCounts(PlanningModel schedule, Map<String, Integer> limits) {
        var byShift = schedule.choices().stream()
                .filter(choice -> inMonth(schedule, choice) && choice.shift().kind().timed()
                        && limits.containsKey(choice.shift().code()))
                .collect(Collectors.groupingBy(choice -> choice.shift().code(), TreeMap::new,
                        Collectors.groupingBy(choice -> choice.placement().employeeId(), TreeMap::new, Collectors.toList())));
        byShift.forEach((code, employees) -> employees.forEach((employee, choices) -> {
            int cap = limits.get(code);
            long fixedCount = choices.stream().filter(choice -> schedule.problem.fixed().contains(choice.placement())).count();
            schedule.checkFixedLimit(CpSatPlanner.FixedLimitType.SHIFT_COUNT, employee, code, fixedCount, cap);
            schedule.guard(ConflictRule.MONTHLY_SHIFT_COUNT, schedule.model.addLessOrEqual(LinearExpr.sum(choices.stream()
                    .map(PlanningModel.Choice::selected).toArray(Literal[]::new)), cap));
        }));
    }

    private void limitTriplets(PlanningModel schedule, List<PlanningModel.Choice> work, Duration minimum) {
        Duration longest = work.stream().map(choice -> Duration.between(choice.start(), choice.end()))
                .max(Comparator.naturalOrder()).orElse(Duration.ZERO);
        for (int i = 0; i < work.size(); i++) {
            var middle = work.get(i);
            for (int j = i + 1; j < work.size(); j++) {
                var last = work.get(j);
                Duration after = Duration.between(middle.end(), last.start());
                if (after.compareTo(minimum) >= 0) break;
                if (after.isNegative()) continue;
                for (int k = i - 1; k >= 0; k--) {
                    var first = work.get(k);
                    Duration before = Duration.between(first.end(), middle.start());
                    if (first.start().isBefore(middle.start().minus(minimum).minus(longest))) break;
                    if (!before.isNegative() && before.plus(after).compareTo(minimum) < 0
                            && (inMonth(schedule, first) || inMonth(schedule, middle) || inMonth(schedule, last))) {
                        // An intervening selected shift would only shorten the adjacent gap.
                        schedule.guard(ConflictRule.CONSECUTIVE_REST, schedule.model.addLessOrEqual(LinearExpr.sum(
                                new Literal[]{first.selected(), middle.selected(), last.selected()}), 2));
                    }
                }
            }
        }
    }

    private boolean inMonth(PlanningModel schedule, PlanningModel.Choice choice) {
        return schedule.problem.month().equals(YearMonth.from(choice.date()));
    }
}
