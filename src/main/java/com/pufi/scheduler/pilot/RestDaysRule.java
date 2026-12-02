package com.pufi.scheduler.pilot;

import com.google.ortools.sat.LinearArgument;
import com.google.ortools.sat.LinearExpr;
import com.pufi.scheduler.pilot.CpSatPlanner.ConflictRule;
import com.pufi.scheduler.pilot.PlanningProblem.Placement;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

final class RestDaysRule implements SolverRule {

    @Override
    public void addTo(PlanningModel schedule) {
        var rule = schedule.problem.profile().restDays();
        if (rule == null || rule.weeklyMinimum() == 0 && rule.monthlyMinimum() == 0) return;

        LocalDate monthStart = schedule.problem.month().atDay(1);
        LocalDate monthEnd = schedule.problem.month().plusMonths(1).atDay(1);
        LocalDate firstWeek = monthStart.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate afterLastWeek = monthEnd.minusDays(1).with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        var catalog = schedule.problem.shiftTypes().stream().collect(Collectors.toMap(ShiftType::code, Function.identity()));
        var known = new HashSet<>(schedule.problem.history());
        known.addAll(schedule.problem.fixed());
        var zone = schedule.problem.zone();

        for (var employee : schedule.problem.employees()) {
            var proposed = schedule.choices().stream().filter(choice -> choice.placement().employeeId().equals(employee.id())
                            && !known.contains(choice.placement()) && interruptsRest(choice.shift(), rule)).toList();
            var fixed = known.stream().filter(row -> row.employeeId().equals(employee.id())
                    && interruptsRest(catalog.get(row.shiftCode()), rule)).toList();

            Map<LocalDate, LinearArgument> busy = new HashMap<>();
            LocalDate firstDate = rule.weeklyMinimum() > 0 ? firstWeek : monthStart;
            LocalDate endDate = rule.weeklyMinimum() > 0 ? afterLastWeek : monthEnd;
            for (LocalDate day : firstDate.datesUntil(endDate).toList()) {
                busy.put(day, busyDay(schedule, day, zone, proposed, fixed, catalog));
            }
            if (rule.weeklyMinimum() > 0) {
                for (LocalDate week = firstWeek; week.isBefore(afterLastWeek); week = week.plusWeeks(1)) {
                    requireRestDays(schedule, busy, week, week.plusWeeks(1), rule.weeklyMinimum(), ConflictRule.WEEKLY_REST_DAYS);
                }
            }
            if (rule.monthlyMinimum() > 0) {
                requireRestDays(schedule, busy, monthStart, monthEnd, rule.monthlyMinimum(), ConflictRule.MONTHLY_REST_DAYS);
            }
        }
    }

    private void requireRestDays(PlanningModel schedule, Map<LocalDate, LinearArgument> busy,
                                 LocalDate start, LocalDate end, int minimum, ConflictRule rule) {
        var occupied = LinearExpr.newBuilder();
        start.datesUntil(end).forEach(day -> occupied.addTerm(busy.get(day), 1));
        schedule.guard(rule, schedule.model.addLessOrEqual(occupied, ChronoUnit.DAYS.between(start, end) - minimum));
    }

    private LinearArgument busyDay(PlanningModel schedule, LocalDate day, ZoneId zone,
                                   List<PlanningModel.Choice> proposed, List<Placement> fixed,
                                   Map<String, ShiftType> catalog) {
        var start = day.atStartOfDay(zone).toInstant();
        var end = day.plusDays(1).atStartOfDay(zone).toInstant();
        for (var row : fixed) {
            var shift = catalog.get(row.shiftCode());
            if (shift.kind() == ShiftType.Kind.VACATION) {
                if (day.equals(row.date())) return LinearExpr.constant(1);
            } else {
                var shiftStart = row.date().atTime(shift.start()).atZone(zone).toInstant();
                var shiftEnd = row.date().plusDays(shift.endDayOffset()).atTime(shift.end()).atZone(zone).toInstant();
                if (shiftStart.isBefore(end) && shiftEnd.isAfter(start)) return LinearExpr.constant(1);
            }
        }

        // A full rest day has no overlap, including an overnight assignment from the previous roster date.
        var choices = proposed.stream().filter(choice -> choice.start().isBefore(end) && choice.end().isAfter(start))
                .map(PlanningModel.Choice::selected).toList();
        if (choices.isEmpty()) return LinearExpr.constant(0);
        if (choices.size() == 1) return choices.getFirst();
        var occupied = schedule.model.newBoolVar("rest_day_occupied");
        schedule.model.addMaxEquality(occupied, choices);
        return occupied;
    }

    private boolean interruptsRest(ShiftType shift, RuleProfile.RestDays rule) {
        return switch (shift.kind()) {
            case WORK -> true;
            case STANDBY -> !rule.standbyCountsAsRest();
            case VACATION -> !rule.vacationCountsAsRest();
            case UNAVAILABLE -> false;
        };
    }
}
