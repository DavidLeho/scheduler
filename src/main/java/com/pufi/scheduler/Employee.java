package com.pufi.scheduler;

import com.pufi.scheduler.planning.PlanningTeam;
import com.pufi.scheduler.planning.WorkAgreement;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.UUID;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.ManyToOne;
import java.util.HashSet;
import java.util.Set;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

@Entity
public class Employee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;
    private int vacationHours;

    @ElementCollection
    private List<String> skills = new ArrayList<>();

    @ManyToOne
    private PlanningTeam planningTeam;

    @ElementCollection
    private Set<Long> eligibleShiftIds = new HashSet<>();

    private Boolean standbyEligible;

    @ElementCollection
    private Set<WorkAgreement> workAgreements = new HashSet<>();

    public List<WorkAgreement> workAgreements() {
        return workAgreements.stream().sorted(Comparator.comparing(WorkAgreement::validFrom).reversed()
                .thenComparing(WorkAgreement::agreementId)).toList();
    }

    public void registerAgreement(WorkAgreement agreement) {
        workAgreements.add(agreement);
    }

    public boolean revokeAgreement(UUID id, LocalDate date) {
        var agreement = workAgreements.stream().filter(row -> row.agreementId().equals(id)).findFirst().orElse(null);
        if (agreement == null || !agreement.canRevokeFrom(date)) return false;
        workAgreements.remove(agreement);
        workAgreements.add(agreement.revokeFrom(date));
        return true;
    }

    public PlanningTeam getPlanningTeam() { return planningTeam; }

    public Set<Long> getEligibleShiftIds() { return eligibleShiftIds; }

    public boolean isStandbyEligible() { return Boolean.TRUE.equals(standbyEligible); }

    public void configurePlanning(PlanningTeam team, Set<Long> shiftIds, boolean eligibleForStandby) {
        planningTeam = team;
        eligibleShiftIds = new HashSet<>(shiftIds);
        standbyEligible = eligibleForStandby;
    }

    public Employee() {
    }

    public Employee(String name, List<String> skills, int vacationHours) {
        this.name = name;
        this.skills = new ArrayList<>(skills);
        this.vacationHours = vacationHours;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getVacationHours() {
        return vacationHours;
    }

    public List<String> getSkills() {
        return skills;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setVacationHours(int vacationHours) {
        this.vacationHours = vacationHours;
    }

    public void setSkills(List<String> skills) {
        this.skills = new ArrayList<>(skills);
    }

    public void removeSkill(String skill) {
        skills.remove(skill);
    }

    public String getSkillsText() {
        StringJoiner joiner = new StringJoiner(",");

        for (String skill : skills) {
            joiner.add(skill);
        }

        return joiner.toString();
    }

    public String getSkillsDisplayText() {
        if (skills.isEmpty()) {
            return "-";
        }

        StringJoiner joiner = new StringJoiner("/");

        for (String skill : skills) {
            joiner.add(skill);
        }

        return joiner.toString();
    }
}