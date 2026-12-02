package com.pufi.scheduler.planning;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public record SkillCoverageSettings(@Column(name = "daily_minimum") int daily,
                                    @Column(name = "day_minimum") int day,
                                    @Column(name = "night_minimum") int night) {
    boolean isValid() {
        return within(daily) && within(day) && within(night);
    }

    boolean isEnabled() {
        return daily != 0 || day != 0 || night != 0;
    }

    private static boolean within(int value) {
        return value >= 0 && value <= 1000;
    }
}
