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
        PlanningModel schedule = buildSchedule(problem, manualRest, false);
        schedule.setObjective(minimizeAdditions);

        CpSolver solver = new CpSolver();
        solver.getParameters().setMaxTimeInSeconds(timeLimit.toNanos() / 1_000_000_000.0);
        CpSolverStatus status = solver.solve(schedule.model);
        if (status != CpSolverStatus.OPTIMAL && status != CpSolverStatus.FEASIBLE) {
            boolean infeasible = status == CpSolverStatus.INFEASIBLE;
            var shortage = infeasible ? schedule.staffingShortage() : null;
            var fixed = infeasible ? schedule.fixedLimit() : null;
            var conflicts = infeasible && shortage == null && fixed == null
                    ? explainInfeasibility(problem, manualRest, timeLimit) : List.<ConflictRule>of();
            return new Result(status, List.of(), null, shortage, fixed, conflicts);
        }

        List<PlanningProblem.Placement> placements = schedule.choices().stream()
                .filter(choice -> YearMonth.from(choice.date()).equals(problem.month()) && solver.booleanValue(choice.selected()))
                .map(PlanningModel.Choice::placement)
                .sorted(Comparator.comparing(PlanningProblem.Placement::date)
                        .thenComparing(PlanningProblem.Placement::employeeId)
                        .thenComparing(PlanningProblem.Placement::shiftCode))
                .toList();
        return new Result(status, placements, minimizeAdditions ? null : solver.objectiveValue(), null, null, List.of());
    }

    private PlanningModel buildSchedule(PlanningProblem problem, RuleProfile.CalendarRest manualRest, boolean diagnostic) {
        PlanningModel schedule = new PlanningModel(problem, diagnostic);
        rules.forEach(rule -> rule.addTo(schedule));
        if (manualRest != null) {
            new CalendarRestRule().addTo(schedule, manualRest, ConflictRule.MANDATORY_24_HOUR_REST);
        }
        return schedule;
    }

    private List<ConflictRule> explainInfeasibility(PlanningProblem problem, RuleProfile.CalendarRest manualRest,
                                                    Duration timeLimit) {
        var diagnostic = buildSchedule(problem, manualRest, true);
        if (!diagnostic.hasDiagnosticAssumptions()) return List.of();

        // Ask CP-SAT for a sufficient set of conflicting hard-rule groups without optimizing the roster.
        var solver = new CpSolver();
        solver.getParameters().setNumWorkers(1);
        solver.getParameters().setMaxTimeInSeconds(Math.min(1.0, timeLimit.toNanos() / 1_000_000_000.0));
        return solver.solve(diagnostic.model) == CpSolverStatus.INFEASIBLE
                ? diagnostic.conflictRules(solver.sufficientAssumptionsForInfeasibility()) : List.of();
    }

    public enum ConflictRule {
        STAFFING, OFFICE_STAFFING, STANDBY_STAFFING, SKILL_COVERAGE, MONTHLY_STANDBY, MONTHLY_WORK,
        MONTHLY_SHIFT_COUNT, OFFICE_SHARE, WEEKLY_WORK, WEEKLY_CONTINUOUS_REST, WEEKLY_REST_DAYS,
        MONTHLY_REST_DAYS, ELAPSED_REST, CONSECUTIVE_REST, MAXIMUM_SHIFT_DURATION,
        AFTER_SHIFT_REST, MANDATORY_24_HOUR_REST, SUNDAY_REST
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
                         StaffingShortage staffingShortage, FixedLimit fixedLimit, List<ConflictRule> conflictRules) {}
}
