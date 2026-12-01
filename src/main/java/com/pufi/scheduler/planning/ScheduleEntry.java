package com.pufi.scheduler.planning;

import com.pufi.scheduler.Assignment;
import java.time.LocalDate;

public record ScheduleEntry(Long employeeId, LocalDate date, String layer, String shiftCode, double hours) {

    public static ScheduleEntry from(Assignment assignment) {
        return new ScheduleEntry(assignment.getEmployeeId(), LocalDate.parse(assignment.getDate()),
                assignment.getAssignmentLayer(), assignment.getShiftCode(), assignment.getHours());
    }

    public static boolean isRestCode(String code) {
        return code != null && ("-".equals(code.trim()) || "SZ".equalsIgnoreCase(code.trim()));
    }

    public boolean isRestMarker() {
        return Assignment.LAYER_NORMAL.equals(layer) && isRestCode(shiftCode);
    }

    public boolean isTwentyFourHours() {
        return isTwentyFourHours(shiftCode, hours);
    }

    static boolean isTwentyFourHours(String shiftCode, double hours) {
        return Double.compare(hours, 24) == 0 && !isRestCode(shiftCode);
    }
}
