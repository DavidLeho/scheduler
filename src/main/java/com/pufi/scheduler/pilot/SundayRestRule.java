package com.pufi.scheduler.pilot;

import com.google.ortools.sat.Literal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

final class SundayRestRule implements SolverRule {

    @Override
    public void addTo(PlanningModel schedule) {
        RuleProfile.SundayRest rest = schedule.problem.profile().sundayRest();
        if (rest.policy().mode() == RuleProfile.Mode.OFF) return;

        List<LocalDate> sundays = schedule.dates.stream().filter(date -> date.getDayOfWeek() == DayOfWeek.SUNDAY).toList();
        for (PlanningProblem.Employee employee : schedule.problem.employees()) {
            List<Literal> occupiedSundays = new ArrayList<>();
            for (LocalDate sunday : sundays) {
                List<Literal> placements = schedule.choices().stream()
                        .filter(choice -> choice.placement().employeeId().equals(employee.id()))
                        .filter(choice -> preventsRest(choice, sunday, schedule.problem.zone(), rest))
                        .<Literal>map(PlanningModel.Choice::selected).toList();
                if (placements.isEmpty()) continue;

                var occupied = schedule.model.newBoolVar("sunday_occupied");
                schedule.model.addMaxEquality(occupied, placements);
                occupiedSundays.add(occupied);
            }
            schedule.limitWithPenalty(occupiedSundays.toArray(Literal[]::new), sundays.size() - rest.minimum(),
                    rest.minimum(), rest.policy(), "sunday_rest", CpSatPlanner.ConflictRule.SUNDAY_REST);
        }
    }

    private boolean preventsRest(PlanningModel.Choice choice, LocalDate sunday, ZoneId zone, RuleProfile.SundayRest rest) {
        return switch (choice.shift().kind()) {
            case WORK -> touches(choice, sunday, zone);
            case STANDBY -> rest.standbyPreventsRest() && touches(choice, sunday, zone);
            case VACATION -> !rest.vacationCountsAsRest() && choice.date().equals(sunday);
            case UNAVAILABLE -> false;
        };
    }

    private boolean touches(PlanningModel.Choice choice, LocalDate date, ZoneId zone) {
        return choice.start().isBefore(date.plusDays(1).atStartOfDay(zone).toInstant())
                && choice.end().isAfter(date.atStartOfDay(zone).toInstant());
    }
}
