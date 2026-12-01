package com.pufi.scheduler.pilot;

import java.time.temporal.ChronoUnit;

final class CalendarRestRule implements SolverRule {

    @Override
    public void addTo(PlanningModel schedule) {
        addTo(schedule, schedule.problem.profile().calendarRest());
    }

    void addTo(PlanningModel schedule, RuleProfile.CalendarRest rest) {
        schedule.constrainPairs((first, second) -> blocks(first, second, rest) || blocks(second, first, rest),
                rest.policy(), "calendar_rest");
    }

    private boolean blocks(PlanningModel.Choice source, PlanningModel.Choice target, RuleProfile.CalendarRest rest) {
        long days = ChronoUnit.DAYS.between(source.date(), target.date());
        return days > 0 && days <= rest.days()
                && rest.triggerCodes().contains(source.shift().code())
                && rest.blockedKinds().contains(target.shift().kind());
    }
}
