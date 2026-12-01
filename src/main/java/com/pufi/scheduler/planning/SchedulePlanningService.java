package com.pufi.scheduler.planning;

import com.pufi.scheduler.Assignment;
import com.pufi.scheduler.AssignmentRepository;
import com.pufi.scheduler.Employee;
import com.pufi.scheduler.EmployeeRepository;
import com.pufi.scheduler.ShiftType;
import com.pufi.scheduler.ShiftTypeRepository;
import com.pufi.scheduler.planning.rules.MandatoryRestRule;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SchedulePlanningService {

    private final ScheduleGenerator generator;
    private final EmployeeRepository employees;
    private final ShiftTypeRepository shifts;
    private final AssignmentRepository assignments;

    public SchedulePlanningService(ScheduleGenerator generator, EmployeeRepository employees,
                                   ShiftTypeRepository shifts, AssignmentRepository assignments) {
        this.generator = generator;
        this.employees = employees;
        this.shifts = shifts;
        this.assignments = assignments;
    }

    @Transactional(readOnly = true)
    public SchedulePreview preview(YearMonth month) {
        return generator.generate(month, employees.findAll(), shifts.findAll(), loadContext(month));
    }

    @Transactional
    public boolean apply(YearMonth month, SchedulePreview accepted) {
        Map<Long, ShiftType> selectedShifts = new HashMap<>();
        // Manual assignment writes lock the shift type before the employee.
        for (Long id : accepted.suggestions().stream().map(SchedulePreview.Suggestion::shiftTypeId)
                .distinct().sorted().toList()) {
            ShiftType shift = shifts.findByIdForScheduling(id).orElse(null);
            if (shift == null) {
                return false;
            }
            selectedShifts.put(id, shift);
        }

        // The demo considers day-wide coverage, so protect writes by all employees in this plan.
        Map<Long, Employee> lockedEmployees = new HashMap<>();
        for (Long id : employees.findAll().stream().map(Employee::getId).sorted().toList()) {
            employees.findByIdForAssignmentWrite(id).ifPresent(employee -> lockedEmployees.put(id, employee));
        }

        SchedulePreview current = generator.generate(month, List.copyOf(lockedEmployees.values()), shifts.findAll(),
                loadContext(month));
        if (!current.equals(accepted)) {
            return false;
        }

        List<Assignment> additions = new ArrayList<>();
        for (SchedulePreview.Suggestion suggestion : current.suggestions()) {
            additions.add(new Assignment(lockedEmployees.get(suggestion.employeeId()), suggestion.date().toString(),
                    Assignment.LAYER_NORMAL, selectedShifts.get(suggestion.shiftTypeId())));
        }
        assignments.saveAll(additions);
        return true;
    }

    private PlanningContext loadContext(YearMonth month) {
        int contextDays = MandatoryRestRule.REST_DAYS;
        LocalDate start = month.atDay(1).minusDays(contextDays);
        LocalDate end = month.atEndOfMonth().plusDays(contextDays + 1);
        List<String> dates = start.datesUntil(end).map(LocalDate::toString).toList();
        return PlanningContext.fromAssignments(assignments.findByAssignmentDateIn(dates));
    }
}
