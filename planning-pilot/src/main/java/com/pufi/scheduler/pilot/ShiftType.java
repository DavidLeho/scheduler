package com.pufi.scheduler.pilot;

import java.time.LocalTime;
import java.util.Objects;
import java.util.Set;

public record ShiftType(String code, Kind kind, LocalTime start, LocalTime end, int endDayOffset,
                        int creditedMinutes, int standbyMinutes, Location location, Set<Period> coverage) {

    public ShiftType {
        if (code == null || code.isBlank()) throw new IllegalArgumentException("Shift code is required");
        Objects.requireNonNull(kind);
        Objects.requireNonNull(location);
        coverage = Set.copyOf(coverage);
        if (endDayOffset < 0 || endDayOffset > 1 || creditedMinutes < 0 || standbyMinutes < 0) {
            throw new IllegalArgumentException("Invalid shift duration or accounting: " + code);
        }
        if (kind.timed()) {
            if (start == null || end == null || (endDayOffset == 0 && !end.isAfter(start))) {
                throw new IllegalArgumentException("Invalid shift interval: " + code);
            }
        } else if (start != null || end != null || endDayOffset != 0 || !coverage.isEmpty()) {
            throw new IllegalArgumentException("A rest marker cannot occupy a shift interval: " + code);
        }
        if ((kind == Kind.STANDBY && creditedMinutes != 0) || (kind != Kind.STANDBY && standbyMinutes != 0)) {
            throw new IllegalArgumentException("Work and standby accounting must stay separate: " + code);
        }
    }

    public enum Kind {
        WORK, STANDBY, VACATION, UNAVAILABLE;

        public boolean timed() {
            return this == WORK || this == STANDBY;
        }
    }

    public enum Location { OFFICE, HOME, NONE }
    public enum Period { DAY, NIGHT }
}
