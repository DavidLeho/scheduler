package com.pufi.scheduler.pilot;

import java.time.Duration;

final class ElapsedRestRule implements SolverRule {

    @Override
    public void addTo(PlanningModel schedule) {
        RuleProfile.ElapsedRest rest = schedule.problem.profile().elapsedRest();
        schedule.constrainPairs((first, second) -> {
            if (first.start() == null || second.start() == null
                    || !rest.kinds().contains(first.shift().kind()) || !rest.kinds().contains(second.shift().kind())) {
                return false;
            }
            Duration gap = first.start().isBefore(second.start())
                    ? Duration.between(first.end(), second.start())
                    : Duration.between(second.end(), first.start());
            return gap.compareTo(Duration.ofMinutes(rest.minimumMinutes())) < 0;
        }, rest.policy(), "elapsed_rest", CpSatPlanner.ConflictRule.ELAPSED_REST);
    }
}
