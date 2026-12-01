package com.pufi.scheduler.planning;

import com.pufi.scheduler.Assignment;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PlanningContext {

    private final Map<LocalDate, List<ScheduleEntry>> entriesByDate = new HashMap<>();

    public PlanningContext(List<ScheduleEntry> entries) {
        entries.forEach(this::add);
    }

    public static PlanningContext fromAssignments(List<Assignment> assignments) {
        return new PlanningContext(assignments.stream().map(ScheduleEntry::from).toList());
    }

    public List<ScheduleEntry> onDate(LocalDate date) {
        return List.copyOf(entriesByDate.getOrDefault(date, List.of()));
    }

    void add(ScheduleEntry entry) {
        entriesByDate.computeIfAbsent(entry.date(), ignored -> new ArrayList<>()).add(entry);
    }
}
