package com.pufi.scheduler.pilot;

import com.google.ortools.sat.IntVar;
import com.google.ortools.sat.LinearExpr;
import com.pufi.scheduler.pilot.PlanningProblem.Employee;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

final class WorkloadBalanceRule implements SolverRule {

    @Override
    public void addTo(PlanningModel schedule) {
        var balance = schedule.problem.profile().workloadBalance();
        if (balance == null || schedule.problem.employees().size() < 2) return;

        if (balance.standbyHoursWeight() > 0) {
            addStandbyBalance(schedule, balance.standbyHoursWeight());
        }
        if (balance.hoursWeight() == 0 && balance.shiftsWeight() == 0 && balance.weekend() == null) return;

        var byEmployee = schedule.choices().stream()
                .filter(choice -> choice.shift().kind() == ShiftType.Kind.WORK && schedule.dates.contains(choice.date()))
                .collect(Collectors.groupingBy(choice -> choice.placement().employeeId()));
        int days = schedule.dates.size();
        long maxMinutes = schedule.problem.shiftTypes().stream().filter(shift -> shift.kind() == ShiftType.Kind.WORK)
                .mapToInt(ShiftType::creditedMinutes).max().orElse(0);
        if (balance.hoursWeight() > 0) {
            addWorkloadSpread(schedule, schedule.problem.employees(), byEmployee, Map.of(), days * maxMinutes,
                    balance.hoursWeight(), ShiftType::creditedMinutes);
        }
        if (balance.shiftsWeight() > 0) {
            addWorkloadSpread(schedule, schedule.problem.employees(), byEmployee, Map.of(), days, balance.shiftsWeight(), shift -> 1);
        }
        if (balance.weekend() != null) {
            addWeekendBalance(schedule, byEmployee, maxMinutes, balance.weekend());
        }
    }

    private void addStandbyBalance(PlanningModel schedule, int weight) {
        var profile = schedule.problem.profile();
        int cap = profile.monthlyStandbyLimitMinutes() == null ? Integer.MAX_VALUE : profile.monthlyStandbyLimitMinutes();
        var typeCaps = profile.shiftLimits().monthlyCounts();
        var standby = schedule.choices().stream()
                .filter(choice -> schedule.dates.contains(choice.date()) && choice.standby()
                        && choice.shift().standbyMinutes() > 0 && choice.shift().standbyMinutes() <= cap
                        && typeCaps.getOrDefault(choice.shift().code(), 1) > 0)
                .collect(Collectors.groupingBy(choice -> choice.placement().employeeId()));

        // Employees without a usable standby type must not contribute an artificial zero to the spread.
        var eligible = schedule.problem.employees().stream()
                .filter(Employee::standbyEligible)
                .filter(employee -> standby.getOrDefault(employee.id(), List.of()).stream()
                        .anyMatch(choice -> employee.canWork(choice.shift())))
                .toList();
        if (eligible.size() < 2) return;

        long maxMinutes = standby.values().stream().flatMap(List::stream)
                .mapToInt(choice -> choice.shift().standbyMinutes()).max().orElse(0);
        addWorkloadSpread(schedule, eligible, standby, Map.of(), schedule.dates.size() * maxMinutes,
                weight, ShiftType::standbyMinutes);
    }

    private void addWeekendBalance(PlanningModel schedule, Map<String, List<PlanningModel.Choice>> current,
                                   long maxMinutes, RuleProfile.WeekendBalance weekend) {
        var before = schedule.problem.month().atDay(1);
        var since = schedule.problem.month().minusMonths(weekend.months() - 1L).atDay(1);
        var catalog = schedule.problem.shiftTypes().stream()
                .collect(Collectors.toMap(ShiftType::code, Function.identity()));
        var history = schedule.problem.history().stream().filter(row -> !row.date().isBefore(since)
                        && row.date().isBefore(before) && isWeekend(row.date())
                        && catalog.get(row.shiftCode()).kind() == ShiftType.Kind.WORK)
                .collect(Collectors.groupingBy(PlanningProblem.Placement::employeeId));
        var upcoming = current.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, entry ->
                entry.getValue().stream().filter(choice -> isWeekend(choice.date())).toList()));
        long days = schedule.dates.stream().filter(WorkloadBalanceRule::isWeekend).count();

        if (weekend.hoursWeight() > 0) {
            var minutes = history.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, entry ->
                    entry.getValue().stream().mapToLong(row -> catalog.get(row.shiftCode()).creditedMinutes()).sum()));
            addWorkloadSpread(schedule, schedule.problem.employees(), upcoming, minutes, days * maxMinutes,
                    weekend.hoursWeight(), ShiftType::creditedMinutes);
        }
        if (weekend.shiftsWeight() > 0) {
            var counts = history.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, entry -> (long) entry.getValue().size()));
            addWorkloadSpread(schedule, schedule.problem.employees(), upcoming, counts, days, weekend.shiftsWeight(), shift -> 1);
        }
    }

    private static boolean isWeekend(LocalDate date) {
        return date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    private void addWorkloadSpread(PlanningModel schedule, List<Employee> employees,
                                   Map<String, List<PlanningModel.Choice>> byEmployee,
                                   Map<String, Long> history, long maximumAddition, int weight,
                                   ToIntFunction<ShiftType> units) {
        long bound = maximumAddition + history.values().stream().mapToLong(Long::longValue).max().orElse(0);
        List<IntVar> totals = new ArrayList<>();
        for (Employee employee : employees) {
            var expression = LinearExpr.newBuilder();
            for (var choice : byEmployee.getOrDefault(employee.id(), List.of())) {
                expression.addTerm(choice.selected(), units.applyAsInt(choice.shift()));
            }
            var total = schedule.model.newIntVar(0, bound, "monthly_workload");
            schedule.model.addEquality(LinearExpr.newBuilder().addTerm(total, 1).addTerm(expression, -1),
                    history.getOrDefault(employee.id(), 0L));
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
