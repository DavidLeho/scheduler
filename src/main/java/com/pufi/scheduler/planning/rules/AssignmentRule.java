package com.pufi.scheduler.planning.rules;

import com.pufi.scheduler.planning.PlanningContext;
import com.pufi.scheduler.planning.ScheduleEntry;
import java.time.LocalDate;
import java.util.Optional;

public interface AssignmentRule {

    Optional<Violation> check(PlanningContext context, ScheduleEntry candidate);

    record Violation(String code, LocalDate date, String layer) {
        public String response() {
            return code + "|" + date + "|" + layer;
        }
    }
}
