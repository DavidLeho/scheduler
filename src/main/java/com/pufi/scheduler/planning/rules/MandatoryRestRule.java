package com.pufi.scheduler.planning.rules;

import com.pufi.scheduler.planning.PlanningContext;
import com.pufi.scheduler.planning.ScheduleEntry;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class MandatoryRestRule implements AssignmentRule {

    public static final int REST_DAYS = 2;

    @Override
    public Optional<Violation> check(PlanningContext context, ScheduleEntry candidate) {
        if (!candidate.isRestMarker()) {
            for (int offset = REST_DAYS; offset >= 1; offset--) {
                for (ScheduleEntry entry : context.onDate(candidate.date().minusDays(offset))) {
                    if (Objects.equals(candidate.employeeId(), entry.employeeId()) && entry.isTwentyFourHours()) {
                        return Optional.of(new Violation("REST_REQUIRED_AFTER_24H", entry.date(), entry.layer()));
                    }
                }
            }
        }

        if (candidate.isTwentyFourHours()) {
            for (int offset = 1; offset <= REST_DAYS; offset++) {
                for (ScheduleEntry entry : context.onDate(candidate.date().plusDays(offset))) {
                    if (Objects.equals(candidate.employeeId(), entry.employeeId()) && !entry.isRestMarker()) {
                        return Optional.of(new Violation("REST_CONFLICT_AFTER_24H", entry.date(), entry.layer()));
                    }
                }
            }
        }

        return Optional.empty();
    }
}
