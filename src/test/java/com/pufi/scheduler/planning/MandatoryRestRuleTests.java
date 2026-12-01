package com.pufi.scheduler.planning;

import com.pufi.scheduler.Assignment;
import com.pufi.scheduler.planning.rules.MandatoryRestRule;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MandatoryRestRuleTests {

    private final MandatoryRestRule rule = new MandatoryRestRule();

    @Test
    void evaluatesPreviouslySuggestedShiftsAtTheYearBoundary() {
        PlanningContext context = new PlanningContext(List.of());
        context.add(new ScheduleEntry(1L, LocalDate.of(2031, 12, 31), Assignment.LAYER_NORMAL, "LONG", 24));

        ScheduleEntry secondRestDay = new ScheduleEntry(1L, LocalDate.of(2032, 1, 2),
                Assignment.LAYER_NORMAL, "DAY", 8);
        assertEquals("REST_REQUIRED_AFTER_24H|2031-12-31|NORMAL",
                rule.check(context, secondRestDay).orElseThrow().response());
        ScheduleEntry thirdDay = new ScheduleEntry(1L, LocalDate.of(2032, 1, 3),
                Assignment.LAYER_NORMAL, "DAY", 8);
        assertTrue(rule.check(context, thirdDay).isEmpty());
    }

    @Test
    void checksBothFollowingDaysButAllowsVacationAndUnavailableMarkers() {
        LocalDate day = LocalDate.of(2032, 2, 28);
        ScheduleEntry candidate = new ScheduleEntry(1L, day, Assignment.LAYER_NORMAL, "LONG", 24);
        PlanningContext context = new PlanningContext(List.of(
                new ScheduleEntry(1L, day.plusDays(1), Assignment.LAYER_NORMAL, "SZ", 8),
                new ScheduleEntry(1L, day.plusDays(2), Assignment.LAYER_NORMAL, "-", 0)
        ));
        assertTrue(rule.check(context, candidate).isEmpty());

        context.add(new ScheduleEntry(1L, day.plusDays(2), Assignment.LAYER_STANDBY, "STANDBY", 8));
        assertEquals("REST_CONFLICT_AFTER_24H|2032-03-01|STANDBY",
                rule.check(context, candidate).orElseThrow().response());
    }
}
