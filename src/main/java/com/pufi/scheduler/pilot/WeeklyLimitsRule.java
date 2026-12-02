package com.pufi.scheduler.pilot;

import com.google.ortools.sat.BoolVar;
import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.Literal;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

final class WeeklyLimitsRule implements SolverRule {

    @Override
    public void addTo(PlanningModel schedule) {
        var settings = schedule.problem.profile().weeklyLimits();
        if (settings == null) return;

        LocalDate monthStart = schedule.problem.month().atDay(1);
        LocalDate periodStart = schedule.problem.month().minusMonths(settings.months() - 1L).atDay(1);
        LocalDate monthEnd = schedule.problem.month().plusMonths(1).atDay(1);
        var catalog = schedule.problem.shiftTypes().stream().collect(Collectors.toMap(ShiftType::code, Function.identity()));
        for (var employee : schedule.problem.employees()) {
            if (settings.averageWorkMinutes() != null) {
                enforceWork(schedule, employee.id(), periodStart, monthStart, monthEnd, settings.averageWorkMinutes(), catalog);
            }
            if (settings.checksRest()) {
                enforceRest(schedule, employee.id(), periodStart, monthStart, monthEnd, settings, catalog);
            }
        }
    }

    private void enforceWork(PlanningModel schedule, String employeeId, LocalDate periodStart, LocalDate monthStart,
                             LocalDate monthEnd, int averageMinutes, Map<String, ShiftType> catalog) {
        long prior = schedule.problem.history().stream().filter(row -> row.employeeId().equals(employeeId)
                        && !row.date().isBefore(periodStart) && row.date().isBefore(monthStart))
                .map(row -> catalog.get(row.shiftCode())).filter(shift -> shift.kind() == ShiftType.Kind.WORK)
                .mapToLong(ShiftType::creditedMinutes).sum();
        var workload = LinearExpr.newBuilder();
        schedule.choices().stream().filter(choice -> choice.placement().employeeId().equals(employeeId)
                        && schedule.dates.contains(choice.date()) && choice.shift().kind() == ShiftType.Kind.WORK)
                .forEach(choice -> workload.addTerm(choice.selected(), 7L * choice.shift().creditedMinutes()));
        // Compare exactly with the average over calendar days, including partial weeks.
        schedule.model.addLessOrEqual(workload,
                averageMinutes * ChronoUnit.DAYS.between(periodStart, monthEnd) - prior * 7);
    }

    private void enforceRest(PlanningModel schedule, String employeeId, LocalDate periodStart, LocalDate monthStart,
                             LocalDate monthEnd, RuleProfile.WeeklyLimits settings, Map<String, ShiftType> catalog) {
        var zone = schedule.problem.zone();
        var known = new HashSet<>(schedule.problem.history());
        known.addAll(schedule.problem.fixed());
        List<BusyInterval> intervals = new ArrayList<>();
        for (var row : known) {
            ShiftType shift = catalog.get(row.shiftCode());
            if (row.employeeId().equals(employeeId) && countsAsBusy(shift, settings)) {
                intervals.add(new BusyInterval(row.date().atTime(shift.start()).atZone(zone).toInstant(),
                        row.date().plusDays(shift.endDayOffset()).atTime(shift.end()).atZone(zone).toInstant(), null));
            }
        }
        schedule.choices().stream().filter(choice -> employeeId.equals(choice.placement().employeeId())
                        && !known.contains(choice.placement()) && countsAsBusy(choice.shift(), settings))
                .map(choice -> new BusyInterval(choice.start(), choice.end(), choice.selected())).forEach(intervals::add);

        var average = LinearExpr.newBuilder();
        int completeWeeks = 0;
        for (LocalDate start = periodStart.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
             start.isBefore(monthEnd); start = start.plusWeeks(1)) {
            LocalDate end = start.plusWeeks(1);
            boolean averageWeek = settings.averageRestMinutes() != null && !start.isBefore(periodStart) && !end.isAfter(monthEnd);
            int minimum = settings.minimumRestMinutes() != null && end.isAfter(monthStart) ? settings.minimumRestMinutes() : 0;
            if (minimum == 0 && !averageWeek) continue;

            Instant from = start.atStartOfDay(zone).toInstant();
            Instant to = end.atStartOfDay(zone).toInstant();
            var gaps = chooseFreeInterval(schedule, intervals, from, to, minimum);
            if (averageWeek) {
                average.addTerm(gaps, 1);
                completeWeeks++;
            }
        }
        if (completeWeeks > 0) {
            schedule.model.addGreaterOrEqual(average, (long) settings.averageRestMinutes() * completeWeeks);
        }
    }

    private LinearExpr chooseFreeInterval(PlanningModel schedule, List<BusyInterval> intervals, Instant from, Instant to,
                                          int minimum) {
        var relevant = intervals.stream().filter(interval -> interval.overlaps(from, to)).toList();
        var starts = new HashSet<>(Set.of(from));
        var ends = new HashSet<>(Set.of(to));
        for (var interval : relevant) {
            if (interval.end().isAfter(from) && interval.end().isBefore(to)) starts.add(interval.end());
            if (interval.start().isAfter(from) && interval.start().isBefore(to)) ends.add(interval.start());
        }

        // A longest free interval starts at the week boundary or at an assignment's end.
        Map<Set<BoolVar>, Long> gaps = new HashMap<>();
        if (minimum == 0) gaps.put(Set.of(), 0L);
        for (Instant start : starts) {
            for (Instant end : ends) {
                long minutes = Duration.between(start, end).toMinutes();
                if (minutes < minimum || !start.isBefore(end)) continue;
                var overlapping = relevant.stream().filter(interval -> interval.overlaps(start, end)).toList();
                if (overlapping.stream().anyMatch(interval -> interval.selected() == null)) continue;
                var blockers = overlapping.stream().map(BusyInterval::selected).collect(Collectors.toUnmodifiableSet());
                gaps.merge(blockers, minutes, Long::max);
            }
        }

        var length = LinearExpr.newBuilder();
        List<Literal> options = new ArrayList<>();
        for (var gap : gaps.entrySet()) {
            var selected = schedule.model.newBoolVar("weekly_rest_interval");
            gap.getKey().forEach(blocker -> schedule.model.addImplication(selected, blocker.not()));
            length.addTerm(selected, gap.getValue());
            options.add(selected);
        }
        schedule.model.addEquality(LinearExpr.sum(options.toArray(Literal[]::new)), 1);
        return length.build();
    }

    private static boolean countsAsBusy(ShiftType shift, RuleProfile.WeeklyLimits settings) {
        return shift.kind() == ShiftType.Kind.WORK || shift.kind() == ShiftType.Kind.STANDBY && settings.standbyInterruptsRest();
    }

    private record BusyInterval(Instant start, Instant end, BoolVar selected) {
        boolean overlaps(Instant from, Instant to) {
            return start.isBefore(to) && end.isAfter(from);
        }
    }
}
