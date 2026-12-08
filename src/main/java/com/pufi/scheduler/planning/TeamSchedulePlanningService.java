package com.pufi.scheduler.planning;

import com.google.ortools.sat.CpSolverStatus;
import com.pufi.scheduler.Assignment;
import com.pufi.scheduler.AssignmentRepository;
import com.pufi.scheduler.Employee;
import com.pufi.scheduler.EmployeeRepository;
import com.pufi.scheduler.HolidayDefaults;
import com.pufi.scheduler.ShiftType;
import com.pufi.scheduler.ShiftTypeRepository;
import com.pufi.scheduler.SkillRepository;
import com.pufi.scheduler.SpecialDay;
import com.pufi.scheduler.SpecialDayRepository;
import com.pufi.scheduler.pilot.CpSatPlanner;
import com.pufi.scheduler.pilot.PlanningProblem;
import com.pufi.scheduler.pilot.PlanningProblem.Placement;
import com.pufi.scheduler.pilot.RuleProfile;
import com.pufi.scheduler.pilot.ShiftType.Kind;
import com.pufi.scheduler.planning.rules.MandatoryRestRule;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TeamSchedulePlanningService {
    private final TeamRuleProfileRepository profiles;
    private final EmployeeRepository employees;
    private final ShiftTypeRepository shifts;
    private final AssignmentRepository assignments;
    private final SpecialDayRepository specialDays;
    private final SkillRepository skills;
    private final ZoneId zone;
    private final CpSatPlanner planner = new CpSatPlanner();

    public TeamSchedulePlanningService(TeamRuleProfileRepository profiles, EmployeeRepository employees,
                                       ShiftTypeRepository shifts, AssignmentRepository assignments,
                                       SpecialDayRepository specialDays, SkillRepository skills,
                                       @Value("${scheduler.planning.zone:Europe/Budapest}") String zone) {
        this.profiles = profiles;
        this.employees = employees;
        this.shifts = shifts;
        this.assignments = assignments;
        this.specialDays = specialDays;
        this.skills = skills;
        this.zone = ZoneId.of(zone);
    }

    @Transactional(readOnly = true)
    public Preview prepare(YearMonth month, long teamId, long profileId) {
        TeamRuleProfile profile = profiles.findById(profileId).orElse(null);
        if (profile == null || profile.getTeam().getId() != teamId) {
            throw new IllegalArgumentException("A kiválasztott szabályprofil nem tartozik ehhez a csapathoz.");
        }
        var members = employees.findAllByPlanningTeamIdOrderByIdAsc(teamId);
        if (members.isEmpty()) {
            throw new IllegalArgumentException("A kiválasztott csapatnak még nincs dolgozója.");
        }
        Snapshot snapshot = snapshot(month, profile, members);
        var solved = planner.solveForCalendar(snapshot.problem(), Duration.ofSeconds(5), snapshot.manualRest());
        List<Suggestion> suggestions = solved.placements().stream()
                .filter(row -> !snapshot.problem().fixed().contains(row))
                .map(row -> suggestion(row, snapshot))
                .toList();
        return new Preview(UUID.randomUUID(), profileId, snapshot, solved.status(), solved.staffingShortage(), solved.fixedLimit(), solved.conflictRules(), suggestions);
    }

    @Transactional
    public boolean apply(Preview preview) {
        var profile = profiles.findForUpdate(preview.profileId()).orElse(null);
        if (profile == null || !profile.getVersion().equals(preview.snapshot().profileVersion())) {
            return false;
        }

        // Match manual assignment lock order: shift types first, then employees, both in ID order.
        Map<Long, ShiftType> lockedShifts = new HashMap<>();
        for (Long id : preview.snapshot().shifts().keySet().stream().sorted().toList()) {
            var shift = shifts.findByIdForScheduling(id).orElse(null);
            if (shift == null) return false;
            lockedShifts.put(id, shift);
        }
        long teamId = profile.getTeam().getId();
        Map<Long, Employee> lockedEmployees = new HashMap<>();
        for (Long id : preview.snapshot().employees().keySet().stream().sorted().toList()) {
            var employee = employees.findByIdForAssignmentWrite(id).orElse(null);
            if (employee == null || employee.getPlanningTeam() == null
                    || !employee.getPlanningTeam().getId().equals(teamId)) {
                return false;
            }
            lockedEmployees.put(id, employee);
        }
        var members = employees.findAllByPlanningTeamIdOrderByIdAsc(teamId);
        try {
            if (!preview.snapshot().equals(snapshot(preview.snapshot().problem().month(), profile, members))) {
                return false;
            }
        } catch (IllegalArgumentException changedConfiguration) {
            return false;
        }
        assignments.saveAll(preview.suggestions().stream().map(row -> new Assignment(
                lockedEmployees.get(row.employeeId()), row.date().toString(), row.assignmentLayer(),
                lockedShifts.get(row.shiftTypeId()))).toList());
        return true;
    }

    private Snapshot snapshot(YearMonth month, TeamRuleProfile profile, List<Employee> members) {
        RuleProfile rules = TeamPlanningInput.rules(profile, profile.getDisabledGroups().contains(PlanningRuleGroup.SKILL_COVERAGE)
                ? List.of() : skills.findAllById(profile.getSkillMinimums().keySet()));
        int context = Math.max(MandatoryRestRule.REST_DAYS, rules.calendarRest().policy().mode() == RuleProfile.Mode.OFF
                ? 0 : rules.calendarRest().days());
        context = Math.max(context, rules.shiftLimits().contextDays());
        var weekly = rules.weeklyLimits();
        LocalDate fixedFrom = month.atDay(1).minusDays(context);
        LocalDate fixedThrough = month.atEndOfMonth().plusDays(context);
        var reference = weekly == null ? null : weekly.periodStart(month);
        boolean weeklyRest = reference != null && weekly.checksRest();
        boolean restDays = rules.restDays() != null && rules.restDays().weeklyMinimum() > 0;
        int loadAfter = weeklyRest || restDays ? Math.max(context, 7) : context;
        LocalDate loadUntil = month.atEndOfMonth().plusDays(loadAfter + 1L);
        var weekend = rules.workloadBalance().weekend();
        LocalDate historyFrom = weekend == null ? month.atDay(1) : month.minusMonths(weekend.months() - 1L).atDay(1);
        if (reference != null) {
            LocalDate weeklyFrom = reference.atDay(1);
            LocalDate weeklyUntil = reference.plusMonths(weekly.months()).atDay(1);
            if (weeklyUntil.isAfter(loadUntil)) loadUntil = weeklyUntil;
            // Load a prior roster date for overnight work at the first week's boundary.
            if (weekly.checksRest()) {
                weeklyFrom = weeklyFrom.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
                        .minusDays(1);
            }
            if (weeklyFrom.isBefore(historyFrom)) historyFrom = weeklyFrom;
        }
        if (restDays) {
            var restFrom = month.atDay(1).minusDays(7);
            if (restFrom.isBefore(historyFrom)) historyFrom = restFrom;
        }
        LocalDate loadFrom = historyFrom.isBefore(fixedFrom) ? historyFrom : fixedFrom;
        List<String> contextDates = loadFrom.datesUntil(loadUntil)
                .map(LocalDate::toString).toList();
        Map<Long, String> memberNames = members.stream().collect(Collectors.toUnmodifiableMap(Employee::getId, Employee::getName));
        var existing = assignments.findByAssignmentDateIn(contextDates).stream()
                .filter(row -> row.getEmployeeId() != null && memberNames.containsKey(row.getEmployeeId())).toList();

        Set<Long> neededShifts = members.stream().flatMap(employee -> employee.getEligibleShiftIds().stream())
                .collect(Collectors.toCollection(HashSet::new));
        for (Assignment row : existing) {
            if (row.getShiftTypeId() == null) {
                throw new IllegalArgumentException("Egy meglévő beosztás műszaktípusa hiányzik.");
            }
            neededShifts.add(row.getShiftTypeId());
        }
        rules.calendarRest().triggerCodes().stream().map(Long::valueOf).forEach(neededShifts::add);
        var configuredStandby = rules.standbyCoverage().values().stream()
                .flatMap(coverage -> coverage.shiftCodes().stream()).map(Long::valueOf)
                .collect(Collectors.toUnmodifiableSet());
        neededShifts.addAll(configuredStandby);
        var types = shifts.findAllById(neededShifts).stream()
                .sorted(Comparator.comparing(ShiftType::getId)).toList();
        if (types.size() != neededShifts.size()) {
            throw new IllegalArgumentException("Egy kiválasztott műszaktípus már nem létezik. Ellenőrizd a profilt és a dolgozókat.");
        }

        if (types.stream().anyMatch(shift -> configuredStandby.contains(shift.getId()) && !shift.isStandby())) {
            throw new IllegalArgumentException("A profilban kiválasztott készenléti típus már nem készenléti műszak.");
        }
        Map<Long, DisplayShift> displayShifts = types.stream()
                .collect(Collectors.toUnmodifiableMap(ShiftType::getId, DisplayShift::from));
        for (Assignment row : existing) {
            if (!row.getAssignmentLayer().equals(displayShifts.get(row.getShiftTypeId()).layer())) {
                throw new IllegalArgumentException("A beosztás sora és műszaktípusa eltér: " + row.getDate()
                        + " (" + row.getShiftCode() + ").");
            }
        }

        var solverMembers = members.stream().map(employee -> new PlanningProblem.Employee(employee.getId().toString(),
                employee.getEligibleShiftIds().stream().map(String::valueOf).collect(Collectors.toUnmodifiableSet()),
                employee.isStandbyEligible(), rules.skillMinimums().isEmpty() ? Set.of() : Set.copyOf(employee.getSkills()),
                hasElevatedWeeklyHours(employee, weekly, reference))).toList();
        var placements = existing.stream().map(row -> new Placement(row.getEmployeeId().toString(),
                LocalDate.parse(row.getDate()), row.getShiftTypeId().toString())).toList();
        Set<Placement> fixed = placements.stream().filter(row -> !row.date().isBefore(fixedFrom)
                        && !row.date().isAfter(fixedThrough))
                .collect(Collectors.toUnmodifiableSet());
        LocalDate firstHistoryDate = historyFrom;
        Set<Placement> history = placements.stream().filter(row -> !row.date().isBefore(firstHistoryDate)
                        && (row.date().isBefore(month.atDay(1)) || row.date().isAfter(month.atEndOfMonth())))
                .collect(Collectors.toUnmodifiableSet());

        Set<LocalDate> holidays = new HashSet<>(HolidayDefaults.getFixedHolidaysForYear(month.getYear()).keySet());
        Set<LocalDate> workingDays = new HashSet<>();
        for (SpecialDay day : specialDays.findBySpecialDateIn(contextDates)) {
            LocalDate date = LocalDate.parse(day.getSpecialDate());
            if (day.isHoliday()) holidays.add(date);
            else holidays.remove(date);
            if (day.isWorkingDay()) workingDays.add(date);
        }
        Set<Placement> prohibited = prohibitedExtendedShifts(month, members, types, fixed);
        var problem = new PlanningProblem(month, zone, rules, solverMembers,
                types.stream().map(TeamPlanningInput::shift).toList(), holidays, workingDays, fixed, history, prohibited);
        // Keep the manual calendar invariant even when the profile disables its own after-shift rule.
        Set<String> mandatoryTriggers = types.stream()
                .filter(shift -> ScheduleEntry.isTwentyFourHours(shift.getCode(), shift.getHours()))
                .map(shift -> shift.getId().toString()).collect(Collectors.toUnmodifiableSet());
        var baseline = new RuleProfile.CalendarRest(new RuleProfile.Policy(RuleProfile.Mode.REQUIRED, 0),
                MandatoryRestRule.REST_DAYS, mandatoryTriggers, Set.of(Kind.WORK, Kind.STANDBY));
        return new Snapshot(profile.getVersion(), problem, baseline, memberNames, displayShifts,
                existing.stream().map(ScheduleEntry::from).collect(Collectors.toUnmodifiableSet()));
    }

    private static boolean hasElevatedWeeklyHours(Employee employee, RuleProfile.WeeklyLimits weekly, YearMonth reference) {
        if (reference == null || weekly.elevatedAverageWorkMinutes() == null) return false;
        LocalDate first = reference.atDay(1);
        LocalDate last = reference.plusMonths(weekly.months() - 1L).atEndOfMonth();
        return employee.workAgreements().stream().anyMatch(agreement ->
                agreement.elevatedWeeklyHoursAllowed() && agreement.covers(first, last));
    }

    private static Set<Placement> prohibitedExtendedShifts(YearMonth month, List<Employee> members, List<ShiftType> types,
                                                            Set<Placement> fixed) {
        var extended = types.stream().filter(ExtendedShiftEligibility::requiresAgreement).toList();
        if (extended.isEmpty()) return Set.of();

        Set<Placement> prohibited = new HashSet<>();
        for (Employee employee : members) {
            String employeeId = employee.getId().toString();
            for (ShiftType shift : extended) {
                String shiftId = shift.getId().toString();
                boolean eligible = employee.getEligibleShiftIds().contains(shift.getId());
                for (LocalDate day = month.atDay(1); !day.isAfter(month.atEndOfMonth()); day = day.plusDays(1)) {
                    var placement = new Placement(employeeId, day, shiftId);
                    if ((eligible || fixed.contains(placement))
                            && ExtendedShiftEligibility.check(employee, shift, day) != ExtendedShiftEligibility.Result.ALLOWED) {
                        if (fixed.contains(placement)) {
                            throw new IllegalArgumentException("Rögzített 24 órás normál műszakhoz hiányzik a műszakjogosultság "
                                    + "vagy az érvényes megállapodás: " + employee.getName() + " (" + day + ").");
                        }
                        prohibited.add(placement);
                    }
                }
            }
        }
        return Set.copyOf(prohibited);
    }

    private static Suggestion suggestion(Placement placement, Snapshot snapshot) {
        long employeeId = Long.parseLong(placement.employeeId());
        long shiftId = Long.parseLong(placement.shiftCode());
        DisplayShift shift = snapshot.shifts().get(shiftId);
        return new Suggestion(placement.date(), employeeId, snapshot.employees().get(employeeId), shiftId,
                shift.code(), shift.hours(), shift.layer());
    }

    record DisplayShift(String code, double hours, String layer) {
        static DisplayShift from(ShiftType shift) {
            return new DisplayShift(shift.getCode(), shift.getHours(),
                    shift.isStandby() ? Assignment.LAYER_STANDBY : Assignment.LAYER_NORMAL);
        }
    }

    record Snapshot(Long profileVersion, PlanningProblem problem, RuleProfile.CalendarRest manualRest,
                    Map<Long, String> employees, Map<Long, DisplayShift> shifts, Set<ScheduleEntry> existing) {
        long unchangedCount() {
            return existing.stream().filter(row -> YearMonth.from(row.date()).equals(problem.month())).count();
        }
    }

    record Preview(UUID token, long profileId, Snapshot snapshot, CpSolverStatus status,
                   CpSatPlanner.StaffingShortage staffingShortage, CpSatPlanner.FixedLimit fixedLimit,
                   List<CpSatPlanner.ConflictRule> conflictRules, List<Suggestion> suggestions) {}

    public record Suggestion(LocalDate date, long employeeId, String employeeName, long shiftTypeId, String shiftCode,
                             double hours, String assignmentLayer) {}
}
