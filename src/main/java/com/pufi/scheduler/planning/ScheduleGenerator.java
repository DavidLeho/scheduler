package com.pufi.scheduler.planning;

import com.pufi.scheduler.Assignment;
import com.pufi.scheduler.Employee;
import com.pufi.scheduler.ShiftType;
import com.pufi.scheduler.planning.rules.AssignmentRule;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ScheduleGenerator {

    private final List<AssignmentRule> rules;

    public ScheduleGenerator(List<AssignmentRule> rules) {
        this.rules = rules;
    }

    SchedulePreview generate(YearMonth month, List<Employee> employees, List<ShiftType> shiftTypes,
                             PlanningContext context) {
        List<Employee> orderedEmployees = employees.stream().sorted(Comparator.comparing(Employee::getId)).toList();
        List<ShiftType> orderedShifts = shiftTypes.stream()
                .filter(shift -> !shift.isStandby() && shift.getCode() != null && !ScheduleEntry.isRestCode(shift.getCode()))
                .sorted(Comparator.comparing(ShiftType::getCode).thenComparing(ShiftType::getId))
                .toList();
        List<SchedulePreview.Suggestion> suggestions = new ArrayList<>();

        for (LocalDate date = month.atDay(1); !date.isAfter(month.atEndOfMonth()); date = date.plusDays(1)) {
            SchedulePreview.Suggestion suggestion = suggest(date, orderedEmployees, orderedShifts, context);
            if (suggestion != null) {
                suggestions.add(suggestion);
            }
        }

        return new SchedulePreview(month.getYear(), month.getMonthValue(), month.lengthOfMonth() - suggestions.size(),
                List.copyOf(suggestions));
    }

    private SchedulePreview.Suggestion suggest(LocalDate date, List<Employee> employees, List<ShiftType> shifts,
                                               PlanningContext context) {
        List<ScheduleEntry> normalEntries = context.onDate(date).stream()
                .filter(entry -> Assignment.LAYER_NORMAL.equals(entry.layer()))
                .toList();
        if (normalEntries.stream().anyMatch(entry -> !entry.isRestMarker())) {
            return null;
        }

        for (Employee employee : employees) {
            if (normalEntries.stream().anyMatch(entry -> employee.getId().equals(entry.employeeId()))) {
                continue;
            }
            for (ShiftType shift : shifts) {
                if (ExtendedShiftEligibility.check(employee, shift, date) != ExtendedShiftEligibility.Result.ALLOWED) {
                    continue;
                }
                ScheduleEntry candidate = new ScheduleEntry(employee.getId(), date, Assignment.LAYER_NORMAL,
                        shift.getCode(), shift.getHours());
                if (rules.stream().allMatch(rule -> rule.check(context, candidate).isEmpty())) {
                    // Later dates must account for suggestions already added to this preview.
                    context.add(candidate);
                    return new SchedulePreview.Suggestion(date, employee.getId(), employee.getName(), shift.getId(),
                            shift.getCode(), shift.getHours());
                }
            }
        }
        return null;
    }
}
