package com.pufi.scheduler.pilot;

import com.google.ortools.sat.BoolVar;
import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.Constraint;
import com.pufi.scheduler.pilot.CpSatPlanner.ConflictRule;
import com.google.ortools.sat.IntVar;
import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.LinearExprBuilder;
import com.google.ortools.sat.Literal;
import com.pufi.scheduler.pilot.PlanningProblem.Employee;
import com.pufi.scheduler.pilot.PlanningProblem.Placement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.stream.Collectors;

final class PlanningModel {

    final CpModel model = new CpModel();
    final PlanningProblem problem;
    final List<LocalDate> dates;
    private final Map<Placement, Choice> choices = new LinkedHashMap<>();
    private final LinearExprBuilder penalties = LinearExpr.newBuilder();
    private boolean hasPenalties;
    private final LinearExprBuilder tieBreakers = LinearExpr.newBuilder();
    private long tieBreakerBound;
    private final Map<String, List<Choice>> fixedByEmployee;
    private CpSatPlanner.StaffingShortage staffingShortage;
    private CpSatPlanner.FixedLimit fixedLimit;

    private final Map<ConflictRule, BoolVar> diagnosticAssumptions;

    PlanningModel(PlanningProblem problem, boolean diagnostic) {
        diagnosticAssumptions = diagnostic ? new EnumMap<>(ConflictRule.class) : null;
        this.problem = problem;
        dates = problem.month().atDay(1).datesUntil(problem.month().atEndOfMonth().plusDays(1)).toList();
        var employees = index(problem.employees(), Employee::id);
        var shifts = index(problem.shiftTypes(), ShiftType::code);
        if (!shifts.keySet().containsAll(problem.profile().calendarRest().triggerCodes())) {
            throw new IllegalArgumentException("Profile references an unknown calendar-rest trigger");
        }

        for (LocalDate date : dates) {
            var standbyCoverage = problem.profile().standbyCoverage().get(problem.dayType(date));
            for (Employee employee : problem.employees()) {
                for (ShiftType shift : problem.shiftTypes()) {
                    var placement = new Placement(employee.id(), date, shift.code());
                    if (shift.kind().timed() && employee.canWork(shift) && !problem.prohibited().contains(placement)
                            && (shift.kind() != ShiftType.Kind.STANDBY || standbyCoverage == null
                            || standbyCoverage.shiftCodes().contains(shift.code()))) {
                        add(placement, shift);
                    }
                }
            }
        }
        // Fixed placements beyond the solve month provide context to the same constraints.
        for (Placement fixed : problem.fixed()) {
            Employee employee = employees.get(fixed.employeeId());
            ShiftType shift = shifts.get(fixed.shiftCode());
            if (employee == null || shift == null) {
                throw new IllegalArgumentException("Unknown employee or shift in fixed placement: " + fixed);
            }

            Choice choice = choices.get(fixed);
            if (choice == null) {
                choice = add(fixed, shift);
            }
            model.addEquality(choice.selected(), 1);
            if (problem.prohibited().contains(fixed) || shift.kind().timed() && !employee.canWork(shift)) {
                model.addEquality(choice.selected(), 0);
            }
        }

        fixedByEmployee = choices.values().stream().filter(choice -> problem.fixed().contains(choice.placement()))
                .collect(Collectors.groupingBy(choice -> choice.placement().employeeId()));
        constrainPairs(PlanningModel::cannotCoexist, new RuleProfile.Policy(RuleProfile.Mode.REQUIRED, 0), "overlap", null);
    }

    private static boolean cannotCoexist(Choice first, Choice second) {
        return first.date().equals(second.date()) && (first.standby() == second.standby()
                || !first.shift().kind().timed() || !second.shift().kind().timed())
                || first.overlaps(second);
    }

    void checkStaffingAvailability(LocalDate date, CpSatPlanner.Coverage coverage, int minimum,
                                   Map<String, List<Choice>> choicesByEmployee, String skill) {
        if (staffingShortage != null) return;
        // A count ignoring the other rules is an upper bound, so a shortage here is conclusive.
        int available = (int) choicesByEmployee.entrySet().stream().filter(entry -> entry.getValue().stream()
                .anyMatch(candidate -> fixedByEmployee.getOrDefault(entry.getKey(), List.of()).stream()
                        .noneMatch(fixed -> !fixed.placement().equals(candidate.placement()) && cannotCoexist(fixed, candidate))))
                .count();
        if (available < minimum) {
            staffingShortage = new CpSatPlanner.StaffingShortage(date, coverage, minimum, available, skill);
        }
    }

    void checkFixedLimit(CpSatPlanner.FixedLimitType type, String employeeId, String shiftCode, long used, int maximum) {
        if (fixedLimit == null && used > maximum) {
            fixedLimit = new CpSatPlanner.FixedLimit(type, employeeId, shiftCode, used, maximum);
        }
    }

    CpSatPlanner.FixedLimit fixedLimit() {
        return fixedLimit;
    }

    CpSatPlanner.StaffingShortage staffingShortage() {
        return staffingShortage;
    }

    Collection<Choice> choices() {
        return choices.values();
    }

    void guard(ConflictRule rule, Constraint constraint) {
        if (diagnosticAssumptions == null || rule == null) return;
        var active = diagnosticAssumptions.computeIfAbsent(rule, group -> {
            var literal = model.newBoolVar(group.name());
            model.addAssumption(literal);
            return literal;
        });
        constraint.onlyEnforceIf(active);
    }

    boolean hasDiagnosticAssumptions() {
        return !diagnosticAssumptions.isEmpty();
    }

    List<ConflictRule> conflictRules(List<Integer> indices) {
        return diagnosticAssumptions.entrySet().stream().filter(entry -> indices.contains(entry.getValue().getIndex()))
                .map(Map.Entry::getKey).toList();
    }

    void constrainPairs(BiPredicate<Choice, Choice> conflicts, RuleProfile.Policy policy, String name, ConflictRule rule) {
        if (policy.mode() == RuleProfile.Mode.OFF) return;

        Map<String, List<Choice>> byEmployee = choices.values().stream()
                .collect(Collectors.groupingBy(choice -> choice.placement().employeeId()));
        for (List<Choice> employeeChoices : byEmployee.values()) {
            for (int i = 0; i < employeeChoices.size(); i++) {
                Choice first = employeeChoices.get(i);
                for (int j = i + 1; j < employeeChoices.size(); j++) {
                    Choice second = employeeChoices.get(j);
                    if (conflicts.test(first, second)) {
                        Literal[] selected = {first.selected(), second.selected()};
                        limitWithPenalty(selected, 1, 1, policy, name, rule);
                    }
                }
            }
        }
    }

    void limitWithPenalty(Literal[] terms, int limit, int maximumViolation, RuleProfile.Policy policy, String name, ConflictRule rule) {
        if (policy.mode() == RuleProfile.Mode.REQUIRED) {
            guard(rule, model.addLessOrEqual(LinearExpr.sum(terms), limit));
        } else if (policy.mode() == RuleProfile.Mode.PREFERRED) {
            IntVar violation = model.newIntVar(0, maximumViolation, name);
            LinearExprBuilder expression = LinearExpr.newBuilder();
            for (Literal term : terms) expression.add(term);
            expression.addTerm(violation, -1);
            model.addLessOrEqual(expression, limit);
            addPenalty(violation, policy.weight());
        }
    }

    void addPenalty(IntVar violation, int weight) {
        penalties.addTerm(violation, weight);
        hasPenalties = true;
    }

    void addTieBreaker(IntVar term, int weight, long maximum) {
        tieBreakers.addTerm(term, weight);
        tieBreakerBound = Math.addExact(tieBreakerBound, Math.multiplyExact(weight, maximum));
    }

    void setObjective(boolean minimizeAdditions) {
        if (!minimizeAdditions && tieBreakerBound == 0) {
            if (hasPenalties) model.minimize(penalties);
            return;
        }

        // Primary profile penalties outweigh extra shifts, which outweigh tie-breaking preferences.
        var objective = LinearExpr.newBuilder();
        long scale = Math.addExact(tieBreakerBound, 1);
        objective.addTerm(penalties, Math.multiplyExact(minimizeAdditions ? choices.size() + 1L : 1L, scale));
        if (minimizeAdditions) {
            for (Choice choice : choices.values()) {
                if (!problem.fixed().contains(choice.placement())) objective.addTerm(choice.selected(), scale);
            }
        }
        objective.addTerm(tieBreakers, 1);
        model.minimize(objective);
    }

    private Choice add(Placement placement, ShiftType shift) {
        Instant start = null;
        Instant end = null;
        if (shift.kind().timed()) {
            start = placement.date().atTime(shift.start()).atZone(problem.zone()).toInstant();
            end = placement.date().plusDays(shift.endDayOffset()).atTime(shift.end()).atZone(problem.zone()).toInstant();
            if (!start.isBefore(end)) throw new IllegalArgumentException("Empty shift interval: " + placement);
        }
        Choice choice = new Choice(placement, shift, model.newBoolVar("shift_" + choices.size()), start, end);
        choices.put(placement, choice);
        return choice;
    }

    private static <T> Map<String, T> index(List<T> values, Function<T, String> key) {
        return values.stream().collect(Collectors.toMap(key, Function.identity()));
    }

    record Choice(Placement placement, ShiftType shift, BoolVar selected, Instant start, Instant end) {
        LocalDate date() {
            return placement.date();
        }

        boolean standby() {
            return shift.kind() == ShiftType.Kind.STANDBY;
        }

        boolean overlaps(Choice other) {
            return start != null && other.start != null && start.isBefore(other.end) && other.start.isBefore(end);
        }
    }
}
