package com.pufi.scheduler.pilot;

import com.google.ortools.Loader;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverStatus;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;

public final class CpSatPlanner {

    private final List<SolverRule> rules = List.of(
            new StaffingRule(), new MonthlyStandbyRule(), new MonthlyWorkRule(),
            new OfficeShareRule(), new WorkloadBalanceRule(), new WeeklyLimitsRule(), new RestDaysRule(), new ElapsedRestRule(), new ShiftLimitsRule(), new CalendarRestRule(), new SundayRestRule()
    );

    public Result solve(PlanningProblem problem, Duration timeLimit) {
        return solve(problem, timeLimit, null, false);
    }

    public Result solveForCalendar(PlanningProblem problem, Duration timeLimit, RuleProfile.CalendarRest manualRest) {
        return solve(problem, timeLimit, manualRest, true);
    }

    private Result solve(PlanningProblem problem, Duration timeLimit, RuleProfile.CalendarRest manualRest,
                         boolean minimizeAdditions) {
        if (timeLimit.isZero() || timeLimit.isNegative()) throw new IllegalArgumentException("Positive time limit required");
        Loader.loadNativeLibraries();
        PlanningModel schedule = new PlanningModel(problem);
        rules.forEach(rule -> rule.addTo(schedule));
        if (manualRest != null) {
            new CalendarRestRule().addTo(schedule, manualRest);
        }
        schedule.setObjective(minimizeAdditions);

        CpSolver solver = new CpSolver();
        solver.getParameters().setMaxTimeInSeconds(timeLimit.toNanos() / 1_000_000_000.0);
        CpSolverStatus status = solver.solve(schedule.model);
        if (status != CpSolverStatus.OPTIMAL && status != CpSolverStatus.FEASIBLE) {
            return new Result(status, List.of(), null,
                    status == CpSolverStatus.INFEASIBLE ? schedule.staffingShortage() : null,
                    status == CpSolverStatus.INFEASIBLE ? schedule.fixedLimit() : null);
        }

        List<PlanningProblem.Placement> placements = schedule.choices().stream()
                .filter(choice -> YearMonth.from(choice.date()).equals(problem.month()) && solver.booleanValue(choice.selected()))
                .map(PlanningModel.Choice::placement)
                .sorted(Comparator.comparing(PlanningProblem.Placement::date)
                        .thenComparing(PlanningProblem.Placement::employeeId)
                        .thenComparing(PlanningProblem.Placement::shiftCode))
                .toList();
        return new Result(status, placements, minimizeAdditions ? null : solver.objectiveValue(), null, null);
    }

    public enum Coverage { DAY, NIGHT, OFFICE, STANDBY_DAY, STANDBY_NIGHT, SKILL, SKILL_DAY, SKILL_NIGHT }

    public record StaffingShortage(LocalDate date, Coverage coverage, int minimum, int available, String skill) {
        public StaffingShortage(LocalDate date, Coverage coverage, int minimum, int available) {
            this(date, coverage, minimum, available, null);
        }
    }

    public enum FixedLimitType { SHIFT_COUNT, STANDBY_MINUTES }

    public record FixedLimit(FixedLimitType type, String employeeId, String shiftCode, long used, int maximum) {}

    public record Result(CpSolverStatus status, List<PlanningProblem.Placement> placements, Double penalty,
                         StaffingShortage staffingShortage, FixedLimit fixedLimit) {}
}
