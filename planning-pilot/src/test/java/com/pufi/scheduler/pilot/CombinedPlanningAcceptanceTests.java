package com.pufi.scheduler.pilot;

import com.google.ortools.sat.CpSolverStatus;
import com.pufi.scheduler.pilot.PlanningProblem.Employee;
import com.pufi.scheduler.pilot.PlanningProblem.Placement;
import com.pufi.scheduler.pilot.RuleProfile.DayType;
import com.pufi.scheduler.pilot.ShiftType.Kind;
import com.pufi.scheduler.pilot.ShiftType.Location;
import com.pufi.scheduler.pilot.ShiftType.Period;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombinedPlanningAcceptanceTests {
    private static final YearMonth MONTH = YearMonth.of(2027, 2);
    private static final ZoneId ZONE = ZoneId.of("Europe/Budapest");
    private static final RuleProfile.Policy REQUIRED = new RuleProfile.Policy(RuleProfile.Mode.REQUIRED, 0);
    private static final RuleProfile.CalendarRest REST = new RuleProfile.CalendarRest(REQUIRED, 2,
            Set.of("LONG"), Set.of(Kind.WORK, Kind.STANDBY));
    private static final Map<String, ShiftType> SHIFTS = Map.of(
            "DAY", new ShiftType("DAY", Kind.WORK, LocalTime.of(8, 0), LocalTime.of(16, 0), 0, 480, 0,
                    Location.OFFICE, Set.of(Period.DAY)),
            "NIGHT", new ShiftType("NIGHT", Kind.WORK, LocalTime.of(16, 0), LocalTime.MIDNIGHT, 1, 480, 0,
                    Location.OFFICE, Set.of(Period.NIGHT)),
            "HOME", new ShiftType("HOME", Kind.WORK, LocalTime.of(16, 0), LocalTime.MIDNIGHT, 1, 480, 0,
                    Location.HOME, Set.of(Period.NIGHT)),
            "ON", new ShiftType("ON", Kind.STANDBY, LocalTime.MIDNIGHT, LocalTime.of(8, 0), 0, 0, 480,
                    Location.NONE, Set.of(Period.NIGHT)),
            "LONG", new ShiftType("LONG", Kind.WORK, LocalTime.of(8, 0), LocalTime.of(8, 0), 1, 1440, 0,
                    Location.OFFICE, Set.of(Period.DAY, Period.NIGHT)),
            "SZ", new ShiftType("SZ", Kind.VACATION, null, null, 0, 480, 0, Location.NONE, Set.of()));

    @Test
    void calendarProfileFillsASyntheticRosterWithAllExistingRuleFamiliesEnabled() {
        var problem = scenario();
        var result = new CpSatPlanner().solveForCalendar(problem, Duration.ofSeconds(5), REST);
        assertTrue(Set.of(CpSolverStatus.OPTIMAL, CpSolverStatus.FEASIBLE).contains(result.status()),
                result.status()::name);
        var rows = result.placements();
        var fixedInMonth = problem.fixed().stream().filter(row -> YearMonth.from(row.date()).equals(MONTH)).toList();
        assertTrue(rows.containsAll(fixedInMonth));
        assertTrue(rows.stream().allMatch(row -> YearMonth.from(row.date()).equals(MONTH)));
        assertTrue(rows.size() - fixedInMonth.size() >= 4);
        for (LocalDate day : MONTH.atDay(1).datesUntil(MONTH.plusMonths(1).atDay(1)).toList()) {
            var assigned = rows.stream().filter(row -> row.date().equals(day)).map(row -> SHIFTS.get(row.shiftCode())).toList();
            assertTrue(assigned.stream().anyMatch(shift -> shift.kind() == Kind.WORK && shift.coverage().contains(Period.DAY)));
            assertTrue(assigned.stream().anyMatch(shift -> shift.kind() == Kind.WORK && shift.coverage().contains(Period.NIGHT)));
            assertTrue(assigned.stream().anyMatch(shift -> shift.kind() == Kind.STANDBY && shift.coverage().contains(Period.NIGHT)));
            assertTrue(assigned.stream().filter(shift -> shift.location() == Location.OFFICE).count()
                    >= (problem.holidays().contains(day) ? 2 : 1));
        }
        for (var employee : problem.employees()) {
            var own = rows.stream().filter(row -> row.employeeId().equals(employee.id())).toList();
            int credited = own.stream().mapToInt(row -> SHIFTS.get(row.shiftCode()).creditedMinutes()).sum();
            int standby = own.stream().mapToInt(row -> SHIFTS.get(row.shiftCode()).standbyMinutes()).sum();
            int worked = own.stream().filter(row -> SHIFTS.get(row.shiftCode()).kind() == Kind.WORK)
                    .mapToInt(row -> SHIFTS.get(row.shiftCode()).creditedMinutes()).sum();
            int office = own.stream().filter(row -> SHIFTS.get(row.shiftCode()).location() == Location.OFFICE)
                    .mapToInt(row -> SHIFTS.get(row.shiftCode()).creditedMinutes()).sum();
            assertTrue(credited >= 64 * 60 && credited <= 96 * 60);
            assertTrue(standby <= 40 * 60);
            assertTrue(office * 100 >= worked * 55);
            assertTrue(own.stream().noneMatch(row -> row.shiftCode().equals("LONG")));
            assertTrue(own.stream().allMatch(row -> row.shiftCode().equals("SZ") || employee.canWork(SHIFTS.get(row.shiftCode()))));
            assertTrue(own.stream().filter(row -> row.date().getDayOfWeek() == DayOfWeek.SUNDAY)
                    .map(Placement::date).distinct().count() < 4);
            var past = problem.history().stream().filter(row -> row.employeeId().equals(employee.id())).toList();
            int historicalWork = past.stream().mapToInt(row -> SHIFTS.get(row.shiftCode()).creditedMinutes()).sum();
            assertTrue((historicalWork + worked) * 7 <= 36 * 60 * 59);
            var busy = java.util.stream.Stream.concat(own.stream(), past.stream())
                    .filter(row -> SHIFTS.get(row.shiftCode()).kind().timed()).toList();
            var normal = busy.stream().filter(row -> SHIFTS.get(row.shiftCode()).kind() == Kind.WORK)
                    .sorted(Comparator.comparing(CombinedPlanningAcceptanceTests::starts)).toList();
            long previousGap = Long.MAX_VALUE;
            for (int index = 1; index < normal.size(); index++) {
                long gap = Duration.between(ends(normal.get(index - 1)), starts(normal.get(index))).toMinutes();
                assertTrue(gap >= 480);
                if (previousGap != Long.MAX_VALUE) assertTrue(previousGap + gap >= 1320);
                previousGap = gap;
            }
            long rest = IntStream.range(0, 4).mapToLong(week -> longestGap(busy, MONTH.atDay(1).plusWeeks(week)))
                    .peek(gap -> assertTrue(gap >= 24 * 60)).sum();
            assertTrue(rest >= 4 * 30 * 60);
        }
        assertTrue(rows.stream().noneMatch(row -> row.employeeId().equals("E0") && row.date().getDayOfMonth() <= 2));
        System.out.printf("Combined trial: %s, %d fixed, %d added%n", result.status(), fixedInMonth.size(),
                rows.size() - fixedInMonth.size());
    }

    @Test
    void fixedWorkAfterThePriorMonthsLongShiftMakesTheSameProfileInfeasible() {
        var problem = scenario();
        var fixed = new HashSet<>(problem.fixed());
        fixed.add(new Placement("E0", MONTH.atDay(2), "ON"));
        var conflict = new PlanningProblem(MONTH, ZONE, problem.profile(), problem.employees(),
                problem.shiftTypes(), problem.holidays(), problem.workingDays(), fixed, problem.history());
        var result = new CpSatPlanner().solveForCalendar(conflict, Duration.ofSeconds(5), REST);
        assertEquals(CpSolverStatus.INFEASIBLE, result.status());
        assertTrue(result.placements().isEmpty());
    }

    @Test
    void inactiveOfficeCoverageDoesNotRemoveTheSharedCalendarRestConstraint() {
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        var elapsed = new RuleProfile.ElapsedRest(off, 0, Set.of(Kind.WORK));
        var afterShift = new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of(Kind.WORK));
        var sunday = new RuleProfile.SundayRest(off, 0, false, false);
        var officeOff = new RuleProfile("office-off", Map.of(), true, elapsed, afterShift, sunday, Map.of());
        var officeOn = new RuleProfile("office-on", Map.of(), true, elapsed, afterShift, sunday,
                Map.of(DayType.HOLIDAY, 1));
        var staff = List.of(new Employee("E0", Set.of("LONG", "DAY"), false));
        var catalog = List.of(SHIFTS.get("LONG"), SHIFTS.get("DAY"));
        var planningDay = MONTH.atDay(1);
        var priorLong = new Placement("E0", planningDay.minusDays(1), "LONG");
        var fixed = Set.of(priorLong);
        var holidays = Set.of(planningDay);
        var planner = new CpSatPlanner();
        var duration = Duration.ofSeconds(5);

        var optional = new PlanningProblem(MONTH, ZONE, officeOff, staff, catalog, holidays, Set.of(), fixed, fixed);
        var result = planner.solveForCalendar(optional, duration, REST);
        assertEquals(CpSolverStatus.OPTIMAL, result.status());
        assertTrue(result.placements().isEmpty());

        var required = new PlanningProblem(MONTH, ZONE, officeOn, staff, catalog, holidays, Set.of(), fixed, fixed);
        assertEquals(CpSolverStatus.INFEASIBLE, planner.solveForCalendar(required, duration, REST).status());

        var conflicting = new PlanningProblem(MONTH, ZONE, officeOff, staff, catalog, holidays, Set.of(),
                Set.of(priorLong, new Placement("E0", planningDay.plusDays(1), "DAY")), fixed);
        assertEquals(CpSolverStatus.INFEASIBLE, planner.solveForCalendar(conflicting, duration, REST).status());
    }

    private static PlanningProblem scenario() {
        // The general counter includes any shift flagged for that period, including standby.
        Map<Period, Integer> staffing = Map.of(Period.DAY, 1, Period.NIGHT, 2);
        var standby = new RuleProfile.StandbyCoverage(Map.of(Period.NIGHT, 1), Set.of("ON"));
        var profile = new RuleProfile("combined", Map.of(DayType.WEEKDAY, staffing, DayType.WEEKEND, staffing,
                DayType.HOLIDAY, staffing), true, new RuleProfile.ElapsedRest(REQUIRED, 480, Set.of(Kind.WORK)),
                REST, new RuleProfile.SundayRest(REQUIRED, 1, true, true),
                Map.of(DayType.WEEKDAY, 1, DayType.WEEKEND, 1, DayType.HOLIDAY, 2),
                Map.of(DayType.WEEKDAY, standby, DayType.WEEKEND, standby, DayType.HOLIDAY, standby),
                40 * 60, new RuleProfile.MonthlyWork(240, 960, 960), new RuleProfile.ShiftLimits(720, 1320),
                new RuleProfile.OfficeShare(60, 5),
                new RuleProfile.WorkloadBalance(1, 1, new RuleProfile.WeekendBalance(2, 1, 1)),
                new RuleProfile.WeeklyLimits(2, 36 * 60, 24 * 60, 30 * 60, true, YearMonth.of(2027, 1)));
        List<Employee> employees = IntStream.range(0, 6)
                .mapToObj(index -> new Employee("E" + index, Set.of("DAY", "NIGHT", "HOME", "ON", "LONG"), true)).toList();
        var fixed = new HashSet<Placement>();
        for (int day = 1; day <= MONTH.lengthOfMonth(); day++) {
            var date = MONTH.atDay(day);
            int index = (day - 1) % employees.size();
            if (day != 6 && day != 19) fixed.add(new Placement("E" + (day == 1 ? 3 : index), date, "DAY"));
            if (day != 8) fixed.add(new Placement("E" + ((index + 2) % employees.size()), date, day == 6 ? "HOME" : "NIGHT"));
            if (day != 10) fixed.add(new Placement("E" + ((index + 4) % employees.size()), date, "ON"));
        }
        fixed.add(new Placement("E1", MONTH.atDay(1), "SZ"));
        var previousLong = new Placement("E0", MONTH.atDay(1).minusDays(1), "LONG");
        fixed.add(previousLong);
        return new PlanningProblem(MONTH, ZONE, profile, employees, List.copyOf(SHIFTS.values()),
                Set.of(MONTH.atDay(14)), Set.of(), fixed, Set.of(previousLong,
                new Placement("E1", LocalDate.of(2027, 1, 9), "DAY")));
    }

    private static long longestGap(List<Placement> rows, LocalDate week) {
        Instant start = week.atStartOfDay(ZONE).toInstant();
        Instant end = week.plusWeeks(1).atStartOfDay(ZONE).toInstant();
        var ordered = rows.stream().sorted(Comparator.comparing(CombinedPlanningAcceptanceTests::starts)).toList();
        Instant cursor = start;
        long best = 0;
        for (Placement row : ordered) {
            Instant stop = ends(row);
            Instant begins = starts(row);
            if (!stop.isAfter(start) || !begins.isBefore(end)) continue;
            best = Math.max(best, Duration.between(cursor, begins).toMinutes());
            if (stop.isAfter(cursor)) cursor = stop;
        }
        return Math.max(best, Duration.between(cursor, end).toMinutes());
    }

    private static Instant ends(Placement row) {
        var shift = SHIFTS.get(row.shiftCode());
        return row.date().plusDays(shift.endDayOffset()).atTime(shift.end()).atZone(ZONE).toInstant();
    }

    private static Instant starts(Placement row) {
        return row.date().atTime(SHIFTS.get(row.shiftCode()).start()).atZone(ZONE).toInstant();
    }
}
