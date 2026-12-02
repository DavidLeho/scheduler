package com.pufi.scheduler.pilot;

import com.google.ortools.sat.CpSolverStatus;
import com.pufi.scheduler.pilot.PlanningProblem.Employee;
import com.pufi.scheduler.pilot.PlanningProblem.Placement;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CpSatPlannerAcceptanceTests {

    private final JsonMapper json = JsonMapper.builder().build();
    private final CpSatPlanner planner = new CpSatPlanner();
    private static final Duration SOLVE_LIMIT = Duration.ofSeconds(10);

    @Test
    void solvesTheSameSyntheticMonthUnderTwoProfiles() throws IOException {
        for (String file : List.of("noc-strict.json", "noc-preferred-rest.json")) {
            PlanningProblem problem = load(file);
            CpSatPlanner.Result result = planner.solve(problem, SOLVE_LIMIT);
            assertFeasible(result);

            var placements = result.placements();
            assertTrue(placements.containsAll(problem.fixed().stream()
                    .filter(fixed -> YearMonth.from(fixed.date()).equals(problem.month())).toList()));
            assertTrue(placements.stream().allMatch(row -> YearMonth.from(row.date()).equals(problem.month())));
            assertFalse(placements.stream().anyMatch(row -> row.employeeId().equals("E02")
                    && row.date().equals(date(4)) && !row.shiftCode().equals("SZ")));

            int minimumDay = problem.profile().holidayOverridesWeekend() ? 2 : 1;
            assertTrue(coverage(problem, placements, date(14), ShiftType.Period.DAY) >= minimumDay);
            assertTrue(coverage(problem, placements, date(14), ShiftType.Period.NIGHT) >= 1);
            for (int day = 1; day <= problem.month().lengthOfMonth(); day++) {
                assertTrue(coverage(problem, placements, date(day), ShiftType.Period.DAY) >= 1);
                assertTrue(coverage(problem, placements, date(day), ShiftType.Period.NIGHT) >= 1);
            }
            assertTrue(placements.contains(new Placement("E01", date(7), "x")));
            assertTrue(coverage(problem, List.of(new Placement("E01", date(7), "x")), date(7), ShiftType.Period.DAY) > 0);
            assertTrue(coverage(problem, List.of(new Placement("E01", date(7), "x")), date(7), ShiftType.Period.NIGHT) > 0);
            assertTrue(placements.stream().allMatch(row -> {
                ShiftType shift = shift(problem, row.shiftCode());
                return !shift.kind().timed() || problem.employees().stream()
                        .anyMatch(employee -> employee.id().equals(row.employeeId()) && employee.canWork(shift));
            }));

            ShiftType longStandby = shift(problem, "xk");
            assertEquals(0, longStandby.creditedMinutes());
            assertEquals(1440, longStandby.standbyMinutes());
        }
    }

    @Test
    void strictProfileUsesFixedPreviousMonthWorkAndBothFollowingDays() throws IOException {
        PlanningProblem problem = load("noc-strict.json");
        CpSatPlanner.Result result = planner.solve(problem, SOLVE_LIMIT);
        assertFeasible(result);
        assertFalse(result.placements().stream().anyMatch(row -> row.employeeId().equals("E01")
                && Set.of(date(1), date(2)).contains(row.date())));
        assertFalse(result.placements().stream().anyMatch(row -> row.employeeId().equals("E04")
                && Set.of(date(14), date(15)).contains(row.date())));
    }

    @Test
    void secondDayAfterStandbyCanBeForbiddenOrPenalizedByProfile() throws IOException {
        Placement afterStandby = new Placement("E04", date(15), "n");
        PlanningProblem strict = withFixed(load("noc-strict.json"), afterStandby);
        assertInfeasible(planner.solve(strict, SOLVE_LIMIT));

        PlanningProblem preferred = withFixed(load("noc-preferred-rest.json"), afterStandby);
        CpSatPlanner.Result result = planner.solve(preferred, SOLVE_LIMIT);
        assertFeasible(result);
        assertTrue(result.placements().contains(afterStandby));
        assertTrue(result.penalty() >= preferred.profile().calendarRest().policy().weight());
    }

    @Test
    void fixedSundaysAllowOneFreeSundayButRuleOutTwo() throws IOException {
        Placement[] workedSundays = {new Placement("E03", date(7), "n"),
                new Placement("E03", date(14), "n"), new Placement("E03", date(21), "n")};
        assertInfeasible(planner.solve(withFixed(load("noc-strict.json"), workedSundays), SOLVE_LIMIT));
        assertFeasible(planner.solve(withFixed(load("noc-preferred-rest.json"), workedSundays), SOLVE_LIMIT));
    }

    @Test
    void ineligibleFixedStandbyIsReportedAsInfeasible() throws IOException {
        PlanningProblem original = load("noc-strict.json");
        List<Employee> employees = new ArrayList<>(original.employees());
        employees.add(new Employee("E07", Set.of("xk"), false));
        PlanningProblem problem = new PlanningProblem(original.month(), original.zone(), original.profile(), employees,
                original.shiftTypes(), original.holidays(), Set.of(new Placement("E07", date(16), "xk")));

        assertInfeasible(planner.solve(problem, SOLVE_LIMIT));
    }

    @Test
    void elapsedRestUsesTheEndOfAnOvernightShift() throws IOException {
        PlanningProblem original = load("noc-preferred-rest.json");
        PlanningProblem shortGap = withFixed(original,
                new Placement("E03", date(3), "é"), new Placement("E03", date(4), "8"));
        assertInfeasible(planner.solve(shortGap, SOLVE_LIMIT));

        RuleProfile before = original.profile();
        RuleProfile restOff = new RuleProfile(before.id(), before.staffingMinimums(), before.holidayOverridesWeekend(),
                new RuleProfile.ElapsedRest(new RuleProfile.Policy(RuleProfile.Mode.OFF, 0), 480, Set.of(ShiftType.Kind.WORK)),
                before.calendarRest(), before.sundayRest());
        PlanningProblem withoutRest = new PlanningProblem(shortGap.month(), shortGap.zone(), restOff,
                shortGap.employees(), shortGap.shiftTypes(), shortGap.holidays(), shortGap.fixed());
        assertFeasible(planner.solve(withoutRest, SOLVE_LIMIT));
    }

    @Test
    void fixedWorkInTheFollowingMonthCanMakeAnOvernightPlacementInfeasible() throws IOException {
        PlanningProblem original = load("noc-preferred-rest.json");
        PlanningProblem conflict = withFixed(original, new Placement("E03", date(28), "é"),
                new Placement("E03", LocalDate.of(2027, 3, 1), "8"));
        assertInfeasible(planner.solve(conflict, SOLVE_LIMIT));
    }

    @Test
    void holidayPrecedenceCanMakeTheSameStaffingDemandFeasibleOrInfeasible() throws IOException {
        PlanningProblem original = load("noc-strict.json");
        var onlyEmployee = new Employee("E01", Set.of("n", "COUNTED-STANDBY"), true);
        // Expose the double-counting edge case with two non-overlapping assignments on one roster date.
        var countedStandby = new ShiftType("COUNTED-STANDBY", ShiftType.Kind.STANDBY,
                LocalTime.of(20, 0), LocalTime.of(8, 0), 1, 0, 720, ShiftType.Location.NONE,
                Set.of(ShiftType.Period.DAY));
        RuleProfile before = original.profile();
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        var minimums = Map.of(RuleProfile.DayType.HOLIDAY, Map.of(ShiftType.Period.DAY, 2),
                RuleProfile.DayType.WEEKEND, Map.of(ShiftType.Period.DAY, 1));
        for (boolean preferHoliday : List.of(true, false)) {
            RuleProfile profile = new RuleProfile(before.id(), minimums, preferHoliday,
                    new RuleProfile.ElapsedRest(off, 0, Set.of()),
                    new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of()),
                    new RuleProfile.SundayRest(off, 0, false, true));
            PlanningProblem problem = new PlanningProblem(original.month(), original.zone(), profile,
                    List.of(onlyEmployee), List.of(shift(original, "n"), countedStandby), original.holidays(), Set.of());
            CpSatPlanner.Result result = planner.solve(problem, SOLVE_LIMIT);
            if (preferHoliday) {
                assertInfeasible(result);
            } else {
                assertFeasible(result);
                assertEquals(1, coverage(problem, result.placements(), date(14), ShiftType.Period.DAY));
            }
        }
    }

    @Test
    void calendarSolveKeepsTheManualRestInvariantAcrossYearsWithTheProfileRuleOff() {
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        var profile = new RuleProfile("rest-off", Map.of(), true,
                new RuleProfile.ElapsedRest(off, 0, Set.of()),
                new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of()),
                new RuleProfile.SundayRest(off, 0, false, false));
        var employee = new Employee("E01", Set.of("ON", "DAY"), true);
        var standby = new ShiftType("ON", ShiftType.Kind.STANDBY, LocalTime.of(8, 0), LocalTime.of(8, 0),
                1, 0, 1440, ShiftType.Location.NONE, Set.of());
        var day = new ShiftType("DAY", ShiftType.Kind.WORK, LocalTime.of(8, 0), LocalTime.of(16, 0),
                0, 480, 0, ShiftType.Location.OFFICE, Set.of());
        var manualRest = new RuleProfile.CalendarRest(new RuleProfile.Policy(RuleProfile.Mode.REQUIRED, 0),
                2, Set.of("ON"), Set.of(ShiftType.Kind.WORK, ShiftType.Kind.STANDBY));
        var problem = new PlanningProblem(YearMonth.of(2028, 1), ZoneId.of("Europe/Budapest"), profile,
                List.of(employee), List.of(standby, day), Set.of(), Set.of(
                    new Placement("E01", LocalDate.of(2027, 12, 31), "ON")));

        var secondDay = new Placement("E01", LocalDate.of(2028, 1, 2), "DAY");
        assertInfeasible(planner.solveForCalendar(withFixed(problem, secondDay), SOLVE_LIMIT, manualRest));

        var thirdDay = new Placement("E01", LocalDate.of(2028, 1, 3), "DAY");
        var result = planner.solveForCalendar(withFixed(problem, thirdDay), SOLVE_LIMIT, manualRest);
        assertFeasible(result);
        assertEquals(List.of(thirdDay), result.placements());
    }

    @Test
    void homeAndStandbyCoverageCannotSatisfyAnOfficeMinimum() {
        var weekday = RuleProfile.DayType.WEEKDAY;
        var home = new ShiftType("HOME", ShiftType.Kind.WORK, LocalTime.of(8, 0), LocalTime.of(16, 0),
                0, 480, 0, ShiftType.Location.HOME, Set.of(ShiftType.Period.DAY));
        var standby = new ShiftType("ON", ShiftType.Kind.STANDBY, LocalTime.of(16, 0), LocalTime.of(20, 0),
                0, 0, 240, ShiftType.Location.OFFICE, Set.of(ShiftType.Period.DAY));
        var employee = new Employee("E01", Set.of("HOME", "ON"), true);

        for (int officeMinimum : List.of(0, 1)) {
            var profile = staffingProfile(Map.of(weekday, Map.of(ShiftType.Period.DAY, 1)),
                    Map.of(weekday, officeMinimum), true);
            var problem = new PlanningProblem(YearMonth.of(2027, 2), ZoneId.of("Europe/Budapest"), profile,
                    List.of(employee), List.of(home, standby), Set.of(), Set.of());
            var result = planner.solve(problem, SOLVE_LIMIT);
            if (officeMinimum == 0) {
                assertFeasible(result);
                assertTrue(coverage(problem, result.placements(), date(1), ShiftType.Period.DAY) >= 1);
            } else {
                assertInfeasible(result);
            }
        }
    }

    @Test
    void officeMinimumUsesTheConfiguredDayTypeAndCountsExistingOfficeWork() {
        var office = new ShiftType("OFFICE", ShiftType.Kind.WORK, LocalTime.of(8, 0), LocalTime.of(16, 0),
                0, 480, 0, ShiftType.Location.OFFICE, Set.of());
        var workers = List.of(new Employee("E01", Set.of("OFFICE"), false),
                new Employee("E02", Set.of("OFFICE"), false));
        var holiday = date(7);
        var workingSaturday = date(6);
        var fixed = new Placement("E01", date(1), "OFFICE");
        var manualRestOff = new RuleProfile.CalendarRest(new RuleProfile.Policy(RuleProfile.Mode.OFF, 0),
                0, Set.of(), Set.of());

        for (boolean preferHoliday : List.of(true, false)) {
            var profile = staffingProfile(Map.of(), Map.of(
                    RuleProfile.DayType.WEEKDAY, 2,
                    RuleProfile.DayType.WEEKEND, 1,
                    RuleProfile.DayType.HOLIDAY, 0), preferHoliday);
            var problem = new PlanningProblem(YearMonth.of(2027, 2), ZoneId.of("Europe/Budapest"), profile,
                    workers, List.of(office), Set.of(holiday), Set.of(workingSaturday), Set.of(fixed));
            var result = planner.solveForCalendar(problem, SOLVE_LIMIT, manualRestOff);
            assertEquals(CpSolverStatus.OPTIMAL, result.status());
            assertTrue(result.placements().contains(fixed));
            assertEquals(2, officeCount(result.placements(), date(1)));
            assertEquals(2, officeCount(result.placements(), workingSaturday));
            assertEquals(1, officeCount(result.placements(), date(13)));
            assertEquals(preferHoliday ? 0 : 1, officeCount(result.placements(), holiday));
        }
    }

    private static RuleProfile staffingProfile(Map<RuleProfile.DayType, Map<ShiftType.Period, Integer>> staffing,
                                               Map<RuleProfile.DayType, Integer> office, boolean preferHoliday) {
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        return new RuleProfile("coverage", staffing, preferHoliday,
                new RuleProfile.ElapsedRest(off, 0, Set.of()),
                new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of()),
                new RuleProfile.SundayRest(off, 0, false, false), office);
    }

    private static long officeCount(List<Placement> rows, LocalDate date) {
        return rows.stream().filter(row -> row.date().equals(date)).map(Placement::employeeId).distinct().count();
    }

    @Test
    void standbyCoverageUsesConfiguredTypesAndKeepsEligibleFixedWork() {
        var day = ShiftType.Period.DAY;
        var night = ShiftType.Period.NIGHT;
        var dayStandby = new ShiftType("DAY-ON", ShiftType.Kind.STANDBY, LocalTime.of(8, 0), LocalTime.of(20, 0),
                0, 0, 720, ShiftType.Location.NONE, Set.of(day));
        var allDayStandby = new ShiftType("ALL-ON", ShiftType.Kind.STANDBY, LocalTime.of(8, 0), LocalTime.of(8, 0),
                1, 0, 1440, ShiftType.Location.NONE, Set.of(day, night));
        var worker = new Employee("E01", Set.of("DAY-ON", "ALL-ON"), true);
        var ineligible = new Employee("E02", Set.of("DAY-ON", "ALL-ON"), false);
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        var calendarOff = new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of());
        var profile = new RuleProfile("standby", Map.of(), true,
                new RuleProfile.ElapsedRest(off, 0, Set.of()), calendarOff,
                new RuleProfile.SundayRest(off, 0, false, false), Map.of(), Map.of(
                RuleProfile.DayType.WEEKDAY, new RuleProfile.StandbyCoverage(Map.of(day, 1), Set.of("DAY-ON")),
                RuleProfile.DayType.WEEKEND, new RuleProfile.StandbyCoverage(Map.of(day, 1, night, 1), Set.of("ALL-ON")),
                RuleProfile.DayType.HOLIDAY, new RuleProfile.StandbyCoverage(Map.of(day, 1, night, 1), Set.of("ALL-ON"))));
        var fixed = new Placement("E01", date(1), "DAY-ON");
        var types = List.of(dayStandby, allDayStandby);
        var holidays = Set.of(date(3));
        var problem = new PlanningProblem(YearMonth.of(2027, 2), ZoneId.of("Europe/Budapest"), profile,
                List.of(worker, ineligible), types, holidays, Set.of(fixed));
        var result = planner.solveForCalendar(problem, SOLVE_LIMIT, calendarOff);
        assertEquals(CpSolverStatus.OPTIMAL, result.status());
        assertEquals(28, result.placements().size());
        assertTrue(result.placements().containsAll(List.of(fixed, new Placement("E01", date(3), "ALL-ON"),
                new Placement("E01", date(6), "ALL-ON"))));
        assertTrue(result.placements().stream().allMatch(row -> row.employeeId().equals("E01")));
        assertInfeasible(planner.solveForCalendar(new PlanningProblem(problem.month(), problem.zone(), profile,
                List.of(ineligible), types, holidays, Set.of()), SOLVE_LIMIT, calendarOff));
    }

    @Test
    void monthlyStandbyLimitIncludesFixedRowsAndExcludesAdjacentMonths() {
        var weekday = RuleProfile.DayType.WEEKDAY;
        var day = ShiftType.Period.DAY;
        var standby = new ShiftType("ON", ShiftType.Kind.STANDBY, LocalTime.of(8, 0), LocalTime.of(20, 0),
                0, 0, 720, ShiftType.Location.NONE, Set.of(day));
        var employee = new Employee("E01", Set.of("ON"), true);
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        var calendarOff = new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of());
        var fixed = new Placement("E01", date(1), "ON");
        var prior = new Placement("E01", LocalDate.of(2027, 1, 31), "ON");
        // February 2027 has twenty weekdays with one required standby each.
        for (int cap : List.of(20 * 720 - 1, 20 * 720)) {
            var profile = new RuleProfile("standby-limit", Map.of(), true,
                    new RuleProfile.ElapsedRest(off, 0, Set.of()), calendarOff,
                    new RuleProfile.SundayRest(off, 0, false, false), Map.of(),
                    Map.of(weekday, new RuleProfile.StandbyCoverage(Map.of(day, 1), Set.of("ON"))), cap);
            var problem = new PlanningProblem(YearMonth.of(2027, 2), ZoneId.of("Europe/Budapest"), profile,
                    List.of(employee), List.of(standby), Set.of(), Set.of(fixed, prior));
            var result = planner.solveForCalendar(problem, SOLVE_LIMIT, calendarOff);
            if (cap < 20 * 720) {
                assertInfeasible(result);
            } else {
                assertFeasible(result);
                assertEquals(20, result.placements().size());
                assertTrue(result.placements().contains(fixed));
            }
        }
    }

    @Test
    void monthlyWorkUsesWorkdaysAndVacationCreditsWithStandbyExcluded() {
        var employee = new Employee("E01", Set.of("WORK", "ON"), true);
        var work = new ShiftType("WORK", ShiftType.Kind.WORK, LocalTime.of(8, 0), LocalTime.of(20, 0),
                0, 720, 0, ShiftType.Location.OFFICE, Set.of());
        var vacation = new ShiftType("SZ", ShiftType.Kind.VACATION, null, null, 0, 480, 0,
                ShiftType.Location.NONE, Set.of());
        var on = new ShiftType("ON", ShiftType.Kind.STANDBY, LocalTime.of(8, 0), LocalTime.of(20, 0),
                0, 0, 720, ShiftType.Location.NONE, Set.of());
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        var calendarOff = new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of());
        var profile = new RuleProfile("monthly-work", Map.of(), false,
                new RuleProfile.ElapsedRest(off, 0, Set.of()), calendarOff,
                new RuleProfile.SundayRest(off, 0, false, false), Map.of(), Map.of(), null,
                new RuleProfile.MonthlyWork(60, 0, 0));
        var fixed = Set.of(new Placement("E01", date(1), "WORK"), new Placement("E01", date(2), "SZ"),
                new Placement("E01", date(3), "ON"),
                new Placement("E01", LocalDate.of(2027, 1, 31), "WORK"));
        var february = YearMonth.of(2027, 2);
        // A weekday holiday and a replacement Saturday keep the target at twenty hours.
        var problem = new PlanningProblem(february, ZoneId.of("Europe/Budapest"), profile,
                List.of(employee), List.of(work, vacation, on), Set.of(date(4)), Set.of(date(6)), fixed);
        var result = planner.solveForCalendar(problem, SOLVE_LIMIT, calendarOff);
        assertEquals(CpSolverStatus.OPTIMAL, result.status());
        assertEquals(3, result.placements().size());
        var oneFewerWorkday = new PlanningProblem(february, problem.zone(), profile, problem.employees(),
                problem.shiftTypes(), problem.holidays(), Set.of(), fixed);
        assertInfeasible(planner.solveForCalendar(oneFewerWorkday, SOLVE_LIMIT, calendarOff));
    }

    @Test
    void consecutiveRestCountsBothGapsAcrossTheYearBoundary() {
        var employee = new Employee("E01", Set.of("FIRST", "SECOND", "SHORT", "EXACT"), false);
        var shifts = List.of(
                normal("FIRST", LocalTime.of(20, 0), LocalTime.of(8, 0)),
                normal("SECOND", LocalTime.of(16, 0), LocalTime.of(4, 0)),
                normal("SHORT", LocalTime.of(17, 0), LocalTime.of(5, 0)),
                normal("EXACT", LocalTime.of(18, 0), LocalTime.of(6, 0)));
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        var calendarOff = new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of());
        var profile = new RuleProfile("rolling-rest", Map.of(), true,
                new RuleProfile.ElapsedRest(new RuleProfile.Policy(RuleProfile.Mode.REQUIRED, 0), 480, Set.of(ShiftType.Kind.WORK)),
                calendarOff, new RuleProfile.SundayRest(off, 0, false, false), Map.of(), Map.of(), null, null,
                new RuleProfile.ShiftLimits(720, 1320));
        var problem = new PlanningProblem(YearMonth.of(2028, 1), ZoneId.of("Europe/Budapest"), profile,
                List.of(employee), shifts, Set.of(), Set.of(new Placement("E01", LocalDate.of(2027, 12, 30), "FIRST"),
                new Placement("E01", LocalDate.of(2027, 12, 31), "SECOND")));
        assertInfeasible(planner.solveForCalendar(withFixed(problem,
                new Placement("E01", LocalDate.of(2028, 1, 1), "SHORT")), SOLVE_LIMIT, calendarOff));
        assertFeasible(planner.solveForCalendar(withFixed(problem,
                new Placement("E01", LocalDate.of(2028, 1, 1), "EXACT")), SOLVE_LIMIT, calendarOff));
    }

    private static ShiftType normal(String code, LocalTime start, LocalTime end) {
        return new ShiftType(code, ShiftType.Kind.WORK, start, end, end.isAfter(start) ? 0 : 1,
                720, 0, ShiftType.Location.OFFICE, Set.of());
    }

    @Test
    void officeShareRequiresTheMinimumAndPrefersTheTargetAmongEquallySizedPlans() {
        var employee = new Employee("E01", Set.of("HOME", "OFFICE-LOW", "OFFICE-HIGH"), false);
        var home = new ShiftType("HOME", ShiftType.Kind.WORK, LocalTime.of(8, 0), LocalTime.of(16, 0),
                0, 480, 0, ShiftType.Location.HOME, Set.of());
        var low = new ShiftType("OFFICE-LOW", ShiftType.Kind.WORK, LocalTime.of(8, 0), LocalTime.of(18, 0),
                0, 600, 0, ShiftType.Location.OFFICE, Set.of());
        var high = new ShiftType("OFFICE-HIGH", ShiftType.Kind.WORK, LocalTime.of(8, 0), LocalTime.of(20, 0),
                0, 720, 0, ShiftType.Location.OFFICE, Set.of());
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        var calendarOff = new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of());
        var profile = new RuleProfile("office-share", Map.of(), true,
                new RuleProfile.ElapsedRest(off, 0, Set.of()), calendarOff,
                new RuleProfile.SundayRest(off, 0, false, false), Map.of(), Map.of(), null, null, null,
                new RuleProfile.OfficeShare(60, 5));
        var fixed = new Placement("E01", date(1), "HOME");
        var month = YearMonth.of(2027, 2);
        var problem = new PlanningProblem(month, ZoneId.of("Europe/Budapest"), profile,
                List.of(employee), List.of(home, low, high), Set.of(), Set.of(fixed));
        var result = planner.solveForCalendar(problem, SOLVE_LIMIT, calendarOff);
        assertEquals(CpSolverStatus.OPTIMAL, result.status());
        assertEquals(2, result.placements().size());
        assertTrue(result.placements().stream().anyMatch(row -> row.shiftCode().equals("OFFICE-HIGH")));
        assertInfeasible(planner.solveForCalendar(new PlanningProblem(month, problem.zone(), profile,
                List.of(employee), List.of(home), Set.of(), Set.of(fixed)), SOLVE_LIMIT, calendarOff));
        assertEquals(List.of(), planner.solveForCalendar(new PlanningProblem(month, problem.zone(), profile,
                List.of(employee), List.of(home, low, high), Set.of(), Set.of()), SOLVE_LIMIT, calendarOff).placements());
    }

    @Test
    void workloadBalanceRedistributesRequiredWorkWithoutAddingExtraShifts() {
        var day = ShiftType.Period.DAY;
        var work = new ShiftType("WORK", ShiftType.Kind.WORK, LocalTime.of(8, 0), LocalTime.of(16, 0),
                0, 480, 0, ShiftType.Location.OFFICE, Set.of(day));
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        var calendarOff = new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of());
        var profile = new RuleProfile("balance", Map.of(RuleProfile.DayType.WEEKDAY, Map.of(day, 1)), true,
                new RuleProfile.ElapsedRest(off, 0, Set.of()), calendarOff,
                new RuleProfile.SundayRest(off, 0, false, false), Map.of(), Map.of(), null, null, null, null,
                new RuleProfile.WorkloadBalance(1, 1));
        var fixed = new Placement("E01", date(1), "WORK");
        var problem = new PlanningProblem(YearMonth.of(2027, 2), ZoneId.of("Europe/Budapest"), profile,
                List.of(new Employee("E01", Set.of("WORK"), false), new Employee("E02", Set.of("WORK"), false)),
                List.of(work), Set.of(), Set.of(fixed));
        var result = planner.solveForCalendar(problem, SOLVE_LIMIT, calendarOff);
        assertEquals(CpSolverStatus.OPTIMAL, result.status());
        assertEquals(20, result.placements().size());
        assertEquals(10, result.placements().stream().filter(row -> row.employeeId().equals("E01")).count());
        assertTrue(result.placements().contains(fixed));
    }

    @Test
    void weekendBalanceUsesPastFullMonthsWithoutAddingShifts() {
        var day = ShiftType.Period.DAY;
        var work = new ShiftType("WORK", ShiftType.Kind.WORK, LocalTime.of(8, 0), LocalTime.of(16, 0),
                0, 480, 0, ShiftType.Location.OFFICE, Set.of(day));
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        var calendarOff = new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of());
        var profile = new RuleProfile("weekend-balance", Map.of(RuleProfile.DayType.WEEKEND, Map.of(day, 1)), true,
                new RuleProfile.ElapsedRest(off, 0, Set.of()), calendarOff,
                new RuleProfile.SundayRest(off, 0, false, false), Map.of(), Map.of(), null, null, null, null,
                new RuleProfile.WorkloadBalance(0, 0, new RuleProfile.WeekendBalance(2, 1, 1)));
        var history = Set.of(new Placement("E01", LocalDate.of(2028, 1, 1), "WORK"),
                new Placement("E01", LocalDate.of(2028, 1, 2), "WORK"),
                new Placement("E01", LocalDate.of(2027, 12, 26), "WORK"),
                new Placement("E02", LocalDate.of(2028, 1, 3), "WORK"));
        var february = YearMonth.of(2028, 2);
        var problem = new PlanningProblem(february, ZoneId.of("Europe/Budapest"), profile,
                List.of(new Employee("E01", Set.of("WORK"), false), new Employee("E02", Set.of("WORK"), false)),
                List.of(work), Set.of(), Set.of(), Set.of(), history);
        var result = planner.solveForCalendar(problem, SOLVE_LIMIT, calendarOff);
        assertEquals(CpSolverStatus.OPTIMAL, result.status());
        assertEquals(8, result.placements().size());
        assertEquals(3, result.placements().stream().filter(row -> row.employeeId().equals("E01")).count());
    }

    @Test
    void weeklyWorkUsesAllSelectedMonthsAcrossTheYearBoundary() {
        var work = new ShiftType("WORK", ShiftType.Kind.WORK, LocalTime.of(8, 0), LocalTime.of(16, 0),
                0, 480, 0, ShiftType.Location.OFFICE, Set.of());
        var member = new Employee("E01", Set.of("WORK"), false);
        var month = YearMonth.of(2028, 1);
        var prior = Set.of(new Placement("E01", LocalDate.of(2027, 12, 4), "WORK"),
                new Placement("E01", LocalDate.of(2027, 12, 5), "WORK"));
        var fixed = Set.of(new Placement("E01", LocalDate.of(2028, 1, 3), "WORK"));
        for (int limit : List.of(162, 163)) {
            var profile = weeklyProfile(new RuleProfile.WeeklyLimits(2, limit, null, null, false));
            var problem = new PlanningProblem(month, ZoneId.of("Europe/Budapest"), profile,
                    List.of(member), List.of(work), Set.of(), Set.of(), fixed, prior);
            var result = planner.solveForCalendar(problem, SOLVE_LIMIT, profile.calendarRest());
            if (limit == 162) assertInfeasible(result);
            else assertFeasible(result);
        }
    }

    @Test
    void weeklyRestRequiresOneContinuousGapUsingBothSidesOfAWeek() {
        var work = normal("WORK", LocalTime.of(8, 0), LocalTime.of(20, 0));
        var member = new Employee("E01", Set.of("WORK"), false);
        var month = YearMonth.of(2028, 1);
        var prior = LocalDate.of(2027, 12, 27).datesUntil(month.atDay(1))
                .map(date -> new Placement("E01", date, "WORK")).collect(java.util.stream.Collectors.toUnmodifiableSet());
        var fixed = Set.of(new Placement("E01", month.atDay(1), "WORK"), new Placement("E01", month.atDay(2), "WORK"));
        for (int limit : List.of(720, 721)) {
            var profile = weeklyProfile(new RuleProfile.WeeklyLimits(2, null, limit, null, false));
            var problem = new PlanningProblem(month, ZoneId.of("Europe/Budapest"), profile,
                    List.of(member), List.of(work), Set.of(), Set.of(), fixed, prior);
            var result = planner.solveForCalendar(problem, SOLVE_LIMIT, profile.calendarRest());
            if (limit == 720) assertFeasible(result);
            else assertInfeasible(result);
        }

        // Every complete week would have to remain empty to average a full week of rest.
        var average = weeklyProfile(new RuleProfile.WeeklyLimits(2, null, null, 168 * 60, false));
        var problem = new PlanningProblem(month, ZoneId.of("Europe/Budapest"), average,
                List.of(member), List.of(work), Set.of(), Set.of(), fixed, prior);
        assertInfeasible(planner.solveForCalendar(problem, SOLVE_LIMIT, average.calendarRest()));
    }

    @Test
    void anchoredWeeklyWindowIncludesLaterMonthsAndStartsANewPeriodOnSchedule() {
        var anchor = YearMonth.of(2028, 1);
        var limits = new RuleProfile.WeeklyLimits(2, 112, null, null, false, anchor);
        assertEquals(null, limits.periodStart(YearMonth.of(2027, 12)));
        assertEquals(anchor, limits.periodStart(YearMonth.of(2028, 2)));
        assertEquals(YearMonth.of(2028, 3), limits.periodStart(YearMonth.of(2028, 3)));
        var work = new ShiftType("WORK", ShiftType.Kind.WORK, LocalTime.of(8, 0), LocalTime.of(16, 0),
                0, 480, 0, ShiftType.Location.OFFICE, Set.of());
        var member = new Employee("E01", Set.of("WORK"), false);
        var profile = weeklyProfile(limits);
        var fixed = Set.of(new Placement("E01", anchor.atDay(3), "WORK"));
        var outside = new Placement("E01", LocalDate.of(2027, 12, 31), "WORK");
        var later = new Placement("E01", LocalDate.of(2028, 2, 1), "WORK");
        var boundary = new PlanningProblem(anchor, ZoneId.of("Europe/Budapest"), profile,
                List.of(member), List.of(work), Set.of(), Set.of(), fixed, Set.of(outside, later));
        assertFeasible(planner.solveForCalendar(boundary, SOLVE_LIMIT, profile.calendarRest()));
        var excess = new PlanningProblem(anchor, boundary.zone(), profile, boundary.employees(), boundary.shiftTypes(),
                Set.of(), Set.of(), fixed, Set.of(outside, later, new Placement("E01", LocalDate.of(2028, 2, 2), "WORK")));
        assertInfeasible(planner.solveForCalendar(excess, SOLVE_LIMIT, profile.calendarRest()));
    }

    private static RuleProfile weeklyProfile(RuleProfile.WeeklyLimits weekly) {
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        return new RuleProfile("weekly", Map.of(), true, new RuleProfile.ElapsedRest(off, 0, Set.of()),
                new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of()),
                new RuleProfile.SundayRest(off, 0, false, false), Map.of(), Map.of(), null, null, null,
                null, null, weekly);
    }

    @Test
    void diagnosesAStaffingShortageFromAnUnavailableEmployee() {
        var office = new ShiftType("WORK", ShiftType.Kind.WORK, LocalTime.of(8, 0), LocalTime.of(16, 0),
                0, 480, 0, ShiftType.Location.OFFICE, Set.of());
        var unavailable = new ShiftType("-", ShiftType.Kind.UNAVAILABLE, null, null, 0, 0, 0,
                ShiftType.Location.NONE, Set.of());
        var profile = staffingProfile(Map.of(), Map.of(RuleProfile.DayType.WEEKDAY, 2), true);
        var problem = new PlanningProblem(YearMonth.of(2027, 2), ZoneId.of("Europe/Budapest"), profile,
                List.of(new Employee("E01", Set.of("WORK"), false), new Employee("E02", Set.of("WORK"), false)),
                List.of(office, unavailable), Set.of(), Set.of(new Placement("E01", date(1), "-")));
        var result = planner.solveForCalendar(problem, SOLVE_LIMIT, profile.calendarRest());
        assertInfeasible(result);
        assertEquals(new CpSatPlanner.StaffingShortage(date(1), CpSatPlanner.Coverage.OFFICE, 2, 1),
                result.staffingShortage());
    }

    @Test
    void monthlyShiftCountAppliesByEmployeeAndTypeOnlyWithinTheRosterMonth() {
        var day = new ShiftType("DAY", ShiftType.Kind.WORK, LocalTime.of(8, 0), LocalTime.of(16, 0),
                0, 480, 0, ShiftType.Location.OFFICE, Set.of(ShiftType.Period.DAY));
        var on = new ShiftType("ON", ShiftType.Kind.STANDBY, LocalTime.of(16, 0), LocalTime.of(20, 0),
                0, 0, 240, ShiftType.Location.NONE, Set.of());
        var members = List.of(new Employee("E01", Set.of("DAY", "ON"), true),
                new Employee("E02", Set.of("DAY"), false));
        var month = YearMonth.of(2028, 1);
        var holiday = month.atDay(6);
        var fixed = Set.of(new Placement("E01", month.atDay(1), "DAY"),
                new Placement("E01", month.atDay(1), "ON"),
                new Placement("E02", month.atDay(1).minusDays(1), "DAY"),
                new Placement("E02", month.plusMonths(1).atDay(1), "DAY"));
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        var rest = new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of());
        for (int standbyCap : List.of(1, 0)) {
            var profile = new RuleProfile("shift-count", Map.of(RuleProfile.DayType.HOLIDAY, Map.of(ShiftType.Period.DAY, 1)),
                    true, new RuleProfile.ElapsedRest(off, 0, Set.of()), rest,
                    new RuleProfile.SundayRest(off, 0, false, false), Map.of(), Map.of(), null, null,
                    new RuleProfile.ShiftLimits(null, null, Map.of("DAY", 1, "ON", standbyCap)));
            var problem = new PlanningProblem(month, ZoneId.of("Europe/Budapest"), profile,
                    members, List.of(day, on), Set.of(holiday), fixed);
            var result = planner.solveForCalendar(problem, SOLVE_LIMIT, rest);
            if (standbyCap == 0) {
                assertInfeasible(result);
                assertEquals(new CpSatPlanner.FixedLimit(CpSatPlanner.FixedLimitType.SHIFT_COUNT, "E01", "ON", 1, 0),
                        result.fixedLimit());
            } else {
                assertFeasible(result);
                assertEquals(Set.of(new Placement("E01", month.atDay(1), "DAY"),
                        new Placement("E01", month.atDay(1), "ON"),
                        new Placement("E02", holiday, "DAY")), Set.copyOf(result.placements()));
            }
        }
    }

    @Test
    void standbyWorkloadBalancesMinutesAmongEligibleEmployeesWithoutAddingExtraShifts() {
        var shortStandby = new ShiftType("SHORT", ShiftType.Kind.STANDBY, LocalTime.of(8, 0), LocalTime.of(12, 0),
                0, 0, 240, ShiftType.Location.NONE, Set.of(ShiftType.Period.DAY));
        var longStandby = new ShiftType("LONG", ShiftType.Kind.STANDBY, LocalTime.of(8, 0), LocalTime.of(16, 0),
                0, 0, 480, ShiftType.Location.NONE, Set.of());
        var excludedType = new ShiftType("EXCLUDED", ShiftType.Kind.STANDBY, LocalTime.of(8, 0), LocalTime.of(12, 0),
                0, 0, 240, ShiftType.Location.NONE, Set.of());
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        var rest = new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of());
        var holidayStandby = new RuleProfile.StandbyCoverage(Map.of(ShiftType.Period.DAY, 1), Set.of("SHORT"));
        var profile = new RuleProfile("standby-balance", Map.of(), true,
                new RuleProfile.ElapsedRest(off, 0, Set.of()), rest,
                new RuleProfile.SundayRest(off, 0, false, false), Map.of(),
                Map.of(RuleProfile.DayType.HOLIDAY, holidayStandby), 720, null,
                new RuleProfile.ShiftLimits(null, null, Map.of("EXCLUDED", 0)), null,
                new RuleProfile.WorkloadBalance(0, 0, null, 2));
        var month = YearMonth.of(2027, 2);
        var fixed = new Placement("E01", month.atDay(1), "LONG");
        var prior = new Placement("E02", month.atDay(1).minusDays(1), "LONG");
        var problem = new PlanningProblem(month, ZoneId.of("Europe/Budapest"), profile,
                List.of(new Employee("E01", Set.of("SHORT", "LONG"), true),
                        new Employee("E02", Set.of("SHORT", "LONG"), true),
                        new Employee("E03", Set.of("SHORT"), false),
                        new Employee("E04", Set.of(), true),
                        new Employee("E05", Set.of("EXCLUDED"), true)),
                List.of(shortStandby, longStandby, excludedType), Set.of(month.atDay(2), month.atDay(3)),
                Set.of(fixed, prior));
        var result = planner.solveForCalendar(problem, SOLVE_LIMIT, rest);
        assertEquals(CpSolverStatus.OPTIMAL, result.status());
        assertEquals(Set.of(fixed, new Placement("E02", month.atDay(2), "SHORT"),
                new Placement("E02", month.atDay(3), "SHORT")), Set.copyOf(result.placements()));
    }

    @Test
    void skillMinimumCountsQualifiedNormalWorkersAcrossDailyAndPeriodRequirements() {
        var day = new ShiftType("DAY", ShiftType.Kind.WORK, LocalTime.of(8, 0), LocalTime.of(16, 0),
                0, 480, 0, ShiftType.Location.OFFICE, Set.of(ShiftType.Period.DAY));
        var night = new ShiftType("NIGHT", ShiftType.Kind.WORK, LocalTime.of(16, 0), LocalTime.MIDNIGHT,
                1, 480, 0, ShiftType.Location.OFFICE, Set.of(ShiftType.Period.NIGHT));
        var on = new ShiftType("ON", ShiftType.Kind.STANDBY, LocalTime.MIDNIGHT, LocalTime.of(4, 0),
                0, 0, 240, ShiftType.Location.NONE, Set.of(ShiftType.Period.NIGHT));
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        var rest = new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of());
        var profile = new RuleProfile("skills", Map.of(), true,
                new RuleProfile.ElapsedRest(off, 0, Set.of()), rest, new RuleProfile.SundayRest(off, 0, false, false),
                Map.of(), Map.of(), null, null, null, null, null, null,
                Map.of("Support", new RuleProfile.SkillMinimum(2, 1, 1)));
        var month = YearMonth.of(2027, 2);
        var fixed = new Placement("E01", month.atDay(1), "DAY");
        var dayEmployee = new Employee("E01", Set.of("DAY"), false, Set.of("Support"));
        var nightEmployee = new Employee("E02", Set.of("NIGHT"), false, Set.of("Support"));
        var standbyOnly = new Employee("E03", Set.of("ON", "NIGHT"), true, Set.of("Other"));
        var qualifiedStandby = new Employee("E04", Set.of("ON"), true, Set.of("Support"));
        var problem = new PlanningProblem(month, ZoneId.of("Europe/Budapest"), profile,
                List.of(dayEmployee, nightEmployee, standbyOnly, qualifiedStandby), List.of(day, night, on),
                Set.of(), Set.of(fixed));
        var result = planner.solveForCalendar(problem, SOLVE_LIMIT, rest);
        assertEquals(CpSolverStatus.OPTIMAL, result.status());
        assertEquals(56, result.placements().size());
        assertTrue(result.placements().contains(fixed));
        assertEquals(28, result.placements().stream().filter(row -> row.employeeId().equals("E02")).count());
        var shortage = planner.solveForCalendar(new PlanningProblem(month, problem.zone(), profile,
                List.of(dayEmployee, standbyOnly, qualifiedStandby), problem.shiftTypes(), Set.of(), Set.of(fixed)),
                SOLVE_LIMIT, rest);
        assertInfeasible(shortage);
        assertEquals(new CpSatPlanner.StaffingShortage(month.atDay(1), CpSatPlanner.Coverage.SKILL, 2, 1, "Support"),
                shortage.staffingShortage());
    }

    @Test
    void weeklyRestDaysUseFullCalendarDaysAndToggleStandbyAndVacationIndependently() {
        var night = normal("NIGHT", LocalTime.of(20, 0), LocalTime.of(8, 0));
        var on = new ShiftType("ON", ShiftType.Kind.STANDBY, LocalTime.of(8, 0), LocalTime.of(12, 0),
                0, 0, 240, ShiftType.Location.NONE, Set.of());
        var vacation = new ShiftType("SZ", ShiftType.Kind.VACATION, null, null, 0, 480, 0,
                ShiftType.Location.NONE, Set.of());
        var employee = new Employee("E01", Set.of("NIGHT", "ON"), true);
        var month = YearMonth.of(2027, 2);
        var fixed = Set.of(new Placement("E01", month.atDay(1).minusDays(1), "NIGHT"),
                new Placement("E01", month.atDay(2), "ON"), new Placement("E01", month.atDay(3), "SZ"));
        for (boolean countStandby : List.of(true, false)) {
            for (boolean countVacation : List.of(true, false)) {
                var profile = restDayProfile(new RuleProfile.RestDays(6, countStandby, countVacation));
                var problem = new PlanningProblem(month, ZoneId.of("Europe/Budapest"), profile,
                        List.of(employee), List.of(night, on, vacation), Set.of(), fixed);
                var result = planner.solveForCalendar(problem, SOLVE_LIMIT, profile.calendarRest());
                if (countStandby && countVacation) {
                    assertFeasible(result);
                    assertEquals(2, result.placements().size());
                } else {
                    assertInfeasible(result);
                }
            }
        }
        var sameDayOnly = restDayProfile(new RuleProfile.RestDays(7, true, true));
        assertInfeasible(planner.solveForCalendar(new PlanningProblem(month, ZoneId.of("Europe/Budapest"),
                sameDayOnly, List.of(employee), List.of(night, on, vacation), Set.of(), fixed),
                SOLVE_LIMIT, sameDayOnly.calendarRest()));
    }

    @Test
    void monthlyRestDaysApplyOnlyToTheTargetMonthIncludingOvernightSpill() {
        var night = normal("NIGHT", LocalTime.of(20, 0), LocalTime.of(8, 0));
        var employee = new Employee("E01", Set.of("NIGHT"), false);
        var month = YearMonth.of(2028, 2);
        var fixed = Set.of(new Placement("E01", month.atDay(1).minusDays(1), "NIGHT"),
                new Placement("E01", month.atEndOfMonth(), "NIGHT"),
                new Placement("E01", month.plusMonths(1).atDay(2), "NIGHT"));
        for (int minimum : List.of(27, 28)) {
            var profile = restDayProfile(new RuleProfile.RestDays(0, minimum, false, false));
            var problem = new PlanningProblem(month, ZoneId.of("Europe/Budapest"), profile,
                    List.of(employee), List.of(night), Set.of(), fixed);
            var result = planner.solveForCalendar(problem, SOLVE_LIMIT, profile.calendarRest());
            if (minimum == 27) {
                assertFeasible(result);
                assertEquals(List.of(new Placement("E01", month.atEndOfMonth(), "NIGHT")), result.placements());
            } else {
                assertInfeasible(result);
            }
        }
    }

    private static RuleProfile restDayProfile(RuleProfile.RestDays days) {
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        return new RuleProfile("rest-days", Map.of(), true, new RuleProfile.ElapsedRest(off, 0, Set.of()),
                new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of()),
                new RuleProfile.SundayRest(off, 0, false, false), Map.of(), Map.of(), null, null, null,
                null, null, null, Map.of(), days);
    }

    @Test
    void explainsWhenFixedStandbyAloneExceedsTheMonthlyHoursCap() {
        var on = new ShiftType("ON", ShiftType.Kind.STANDBY, LocalTime.of(8, 0), LocalTime.of(16, 0),
                0, 0, 480, ShiftType.Location.NONE, Set.of());
        var employee = new Employee("E01", Set.of("ON"), true);
        var month = YearMonth.of(2028, 1);
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        var rest = new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of());
        var profile = new RuleProfile("fixed-standby", Map.of(), true,
                new RuleProfile.ElapsedRest(off, 0, Set.of()), rest, new RuleProfile.SundayRest(off, 0, false, false),
                Map.of(), Map.of(), 900);
        var fixed = Set.of(new Placement("E01", month.atDay(1), "ON"),
                new Placement("E01", month.atDay(2), "ON"),
                new Placement("E01", month.atDay(1).minusDays(1), "ON"));
        var result = planner.solveForCalendar(new PlanningProblem(month, ZoneId.of("Europe/Budapest"),
                profile, List.of(employee), List.of(on), Set.of(), fixed), SOLVE_LIMIT, rest);
        assertInfeasible(result);
        assertEquals(new CpSatPlanner.FixedLimit(CpSatPlanner.FixedLimitType.STANDBY_MINUTES, "E01", null, 960, 900),
                result.fixedLimit());
    }

    @Test
    void explainsInfeasibilityFromRulesThatAreFeasibleIndividually() {
        var shift = new ShiftType("DAY", ShiftType.Kind.WORK, LocalTime.of(8, 0), LocalTime.of(16, 0),
                0, 480, 0, ShiftType.Location.OFFICE, Set.of(ShiftType.Period.DAY));
        var employee = new Employee("E01", Set.of("DAY"), false);
        var month = YearMonth.of(2027, 2);
        var off = new RuleProfile.Policy(RuleProfile.Mode.OFF, 0);
        var rest = new RuleProfile.CalendarRest(off, 0, Set.of(), Set.of());

        for (boolean staffing : List.of(true, false)) {
            for (boolean restDays : List.of(true, false)) {
                if (!staffing && !restDays) continue;
                var profile = new RuleProfile("conflicting-rules", staffing
                        ? Map.of(RuleProfile.DayType.HOLIDAY, Map.of(ShiftType.Period.DAY, 1)) : Map.of(),
                        true, new RuleProfile.ElapsedRest(off, 0, Set.of()), rest,
                        new RuleProfile.SundayRest(off, 0, false, false), Map.of(), Map.of(), null, null, null, null,
                        null, null, Map.of(), restDays ? new RuleProfile.RestDays(0, 28, false, false) : null);
                var result = planner.solveForCalendar(new PlanningProblem(month, ZoneId.of("Europe/Budapest"),
                        profile, List.of(employee), List.of(shift), Set.of(month.atDay(1)), Set.of()), SOLVE_LIMIT, rest);
                if (staffing && restDays) {
                    assertInfeasible(result);
                    assertEquals(List.of(CpSatPlanner.ConflictRule.STAFFING, CpSatPlanner.ConflictRule.MONTHLY_REST_DAYS),
                            result.conflictRules());
                } else {
                    assertFeasible(result);
                    assertTrue(result.conflictRules().isEmpty());
                }
            }
        }
    }

    private PlanningProblem load(String profileName) throws IOException {
        PilotData data = read("noc-month.json", PilotData.class);
        return new PlanningProblem(data.month(), data.zone(), read(profileName, RuleProfile.class), data.employees(),
                data.shiftTypes(), data.holidays(), data.fixed());
    }

    private <T> T read(String file, Class<T> type) throws IOException {
        try (InputStream input = getClass().getResourceAsStream("/" + file)) {
            if (input == null) throw new IOException("Missing sample configuration: " + file);
            return json.readValue(input, type);
        }
    }

    private static PlanningProblem withFixed(PlanningProblem problem, Placement... added) {
        Set<Placement> fixed = new HashSet<>(problem.fixed());
        fixed.addAll(List.of(added));
        return new PlanningProblem(problem.month(), problem.zone(), problem.profile(), problem.employees(),
                problem.shiftTypes(), problem.holidays(), fixed);
    }

    private static long coverage(PlanningProblem problem, List<Placement> placements,
                                 LocalDate date, ShiftType.Period period) {
        return placements.stream().filter(row -> row.date().equals(date))
                .filter(row -> shift(problem, row.shiftCode()).coverage().contains(period))
                .map(Placement::employeeId).distinct().count();
    }

    private static ShiftType shift(PlanningProblem problem, String code) {
        return problem.shiftTypes().stream().filter(shift -> shift.code().equals(code)).findFirst().orElseThrow();
    }

    private static LocalDate date(int day) {
        return LocalDate.of(2027, 2, day);
    }

    private static void assertFeasible(CpSatPlanner.Result result) {
        assertTrue(result.status() == CpSolverStatus.OPTIMAL || result.status() == CpSolverStatus.FEASIBLE,
                result.status()::name);
    }

    private static void assertInfeasible(CpSatPlanner.Result result) {
        assertEquals(CpSolverStatus.INFEASIBLE, result.status());
        assertTrue(result.placements().isEmpty());
    }

    private record PilotData(YearMonth month, ZoneId zone, Set<LocalDate> holidays, List<Employee> employees,
                             List<ShiftType> shiftTypes, Set<Placement> fixed) {}
}
