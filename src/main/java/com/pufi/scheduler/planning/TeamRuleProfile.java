package com.pufi.scheduler.planning;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"team_id", "name"}))
public class TeamRuleProfile {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @ManyToOne(optional = false)
    private PlanningTeam team;

    @Column(nullable = false, length = 100)
    private String name;

    @Embedded
    private PlanningRules rules;

    // Profiles created before group switches have no rows and retain their original behavior.
    @ElementCollection
    @CollectionTable(name = "team_rule_profile_disabled_groups", joinColumns = @JoinColumn(name = "profile_id"),
            uniqueConstraints = @UniqueConstraint(columnNames = {"profile_id", "rule_group"}))
    @Enumerated(EnumType.STRING)
    @Column(name = "rule_group", nullable = false)
    private Set<PlanningRuleGroup> disabledGroups = new HashSet<>();

    @ElementCollection
    private Set<Long> restTriggerShiftIds = new HashSet<>();

    @ElementCollection
    private Set<Long> weekdayStandbyShiftIds = new HashSet<>();

    @ElementCollection
    private Set<Long> weekendStandbyShiftIds = new HashSet<>();

    @ElementCollection
    private Set<Long> holidayStandbyShiftIds = new HashSet<>();

    @ElementCollection
    @CollectionTable(name = "team_rule_profile_monthly_shift_limits", joinColumns = @JoinColumn(name = "profile_id"))
    @MapKeyColumn(name = "shift_type_id")
    @Column(name = "maximum_count", nullable = false)
    private Map<Long, Integer> monthlyShiftLimits = new HashMap<>();

    @ElementCollection
    @CollectionTable(name = "team_rule_profile_skill_minimums", joinColumns = @JoinColumn(name = "profile_id"))
    @MapKeyColumn(name = "skill_id")
    private Map<Long, SkillCoverageSettings> skillMinimums = new HashMap<>();

    protected TeamRuleProfile() {}

    public TeamRuleProfile(PlanningTeam team) {
        this.team = team;
    }

    public void update(String name, PlanningRules rules, Set<Long> restTriggerShiftIds) {
        this.name = name;
        this.rules = rules;
        this.restTriggerShiftIds.clear();
        this.restTriggerShiftIds.addAll(restTriggerShiftIds);
    }

    public void configureStandby(Set<Long> weekday, Set<Long> weekend, Set<Long> holiday) {
        weekdayStandbyShiftIds.clear();
        weekdayStandbyShiftIds.addAll(weekday);
        weekendStandbyShiftIds.clear();
        weekendStandbyShiftIds.addAll(weekend);
        holidayStandbyShiftIds.clear();
        holidayStandbyShiftIds.addAll(holiday);
    }

    public void configureSkillMinimums(Map<Long, SkillCoverageSettings> minimums) {
        skillMinimums.keySet().retainAll(minimums.keySet());
        skillMinimums.putAll(minimums);
    }

    public Map<Long, SkillCoverageSettings> getSkillMinimums() { return skillMinimums; }

    public void configureMonthlyShiftLimits(Map<Long, Integer> limits) {
        monthlyShiftLimits.keySet().retainAll(limits.keySet());
        monthlyShiftLimits.putAll(limits);
    }

    public Map<Long, Integer> getMonthlyShiftLimits() { return monthlyShiftLimits; }

    public Set<Long> getWeekdayStandbyShiftIds() { return weekdayStandbyShiftIds; }
    public Set<Long> getWeekendStandbyShiftIds() { return weekendStandbyShiftIds; }
    public Set<Long> getHolidayStandbyShiftIds() { return holidayStandbyShiftIds; }

    public Long getId() { return id; }

    public Long getVersion() { return version; }

    public PlanningTeam getTeam() { return team; }

    public String getName() { return name; }

    public PlanningRules getRules() { return rules; }

    public Set<Long> getRestTriggerShiftIds() { return restTriggerShiftIds; }

    public Set<PlanningRuleGroup> getDisabledGroups() { return Set.copyOf(disabledGroups); }

    public void configureDisabledGroups(Set<PlanningRuleGroup> groups) {
        disabledGroups.retainAll(groups);
        disabledGroups.addAll(groups);
    }
}
