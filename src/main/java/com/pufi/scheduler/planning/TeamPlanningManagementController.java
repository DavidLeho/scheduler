package com.pufi.scheduler.planning;

import com.pufi.scheduler.ShiftTypeRepository;
import com.pufi.scheduler.SkillRepository;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class TeamPlanningManagementController {
    private final PlanningTeamRepository teams;
    private final TeamRuleProfileRepository profiles;
    private final ShiftTypeRepository shifts;
    private final SkillRepository skills;

    public TeamPlanningManagementController(PlanningTeamRepository teams, TeamRuleProfileRepository profiles,
                                            ShiftTypeRepository shifts, SkillRepository skills) {
        this.teams = teams;
        this.profiles = profiles;
        this.shifts = shifts;
        this.skills = skills;
    }

    @PostMapping("/planning-teams")
    public String addTeam(@RequestParam String name, @RequestParam int year, @RequestParam int month,
                          RedirectAttributes redirect) {
        String cleaned = name.strip();
        if (cleaned.isEmpty() || cleaned.length() > 100 || teams.existsByNameIgnoreCase(cleaned)) {
            return finish(year, month, redirect, "Adj meg egy egyedi, legfeljebb 100 karakteres csapatnevet.", false);
        }
        try {
            teams.saveAndFlush(new PlanningTeam(cleaned));
            return finish(year, month, redirect, "A csapat létrejött.", true);
        } catch (DataIntegrityViolationException exception) {
            return finish(year, month, redirect, "A csapatnév már foglalt.", false);
        }
    }

    @Transactional
    @PostMapping("/planning-profiles")
    public String saveProfile(@RequestParam(required = false) Long id, @RequestParam Long teamId,
                              @RequestParam String name, @ModelAttribute PlanningRules rules, BindingResult binding,
                              @ModelAttribute MonthlyShiftLimitForm monthlyShiftLimits, BindingResult limitBinding,
                              @RequestParam(defaultValue = "false") boolean monthlyShiftLimitsSubmitted,
                              @ModelAttribute SkillMinimumForm skillMinimums, BindingResult skillBinding,
                              @RequestParam(defaultValue = "false") boolean skillMinimumsSubmitted,
                              @RequestParam(required = false) Set<Long> restTriggerShiftIds,
                              @RequestParam(required = false) Set<Long> weekdayStandbyShiftIds,
                              @RequestParam(required = false) Set<Long> weekendStandbyShiftIds,
                              @RequestParam(required = false) Set<Long> holidayStandbyShiftIds,
                              @RequestParam(required = false) Set<PlanningRuleGroup> disabledGroups,
                              @RequestParam(defaultValue = "false") boolean ruleGroupsSubmitted,
                              @RequestParam int year, @RequestParam int month, RedirectAttributes redirect) {
        PlanningTeam team = teams.findById(teamId).orElse(null);
        String cleaned = name.strip();
        Set<Long> triggers = restTriggerShiftIds == null ? Set.of() : restTriggerShiftIds;
        boolean duplicate = id == null ? profiles.existsByTeamIdAndNameIgnoreCase(teamId, cleaned)
                : profiles.existsByTeamIdAndNameIgnoreCaseAndIdNot(teamId, cleaned, id);
        if (team == null || cleaned.isEmpty() || cleaned.length() > 100 || duplicate) {
            return finish(year, month, redirect, "Válassz csapatot, és adj meg egy egyedi profilnevet.", false);
        }
        if (binding.hasErrors() || !rules.isValid()
                || rules.calendarRestMode() != PlanningRules.Mode.OFF && triggers.isEmpty()
                || shifts.findAllById(triggers).size() != triggers.size()) {
            return finish(year, month, redirect, "Ellenőrizd az aktív szabályok értékeit és műszaktípusait.", false);
        }
        TeamRuleProfile profile = id == null ? new TeamRuleProfile(team) : profiles.findForUpdate(id).orElse(null);
        if (profile == null || !profile.getTeam().getId().equals(teamId)) {
            return finish(year, month, redirect, "A profil nem található a kiválasztott csapatnál.", false);
        }
        var weekdayStandby = selectedIds(weekdayStandbyShiftIds);
        var weekendStandby = selectedIds(weekendStandbyShiftIds);
        var holidayStandby = selectedIds(holidayStandbyShiftIds);
        if (!validStandby(weekdayStandby, rules.weekdayStandbyDay(), rules.weekdayStandbyNight())
                || !validStandby(weekendStandby, rules.weekendStandbyDay(), rules.weekendStandbyNight())
                || !validStandby(holidayStandby, rules.holidayStandbyDay(), rules.holidayStandbyNight())) {
            return finish(year, month, redirect, "Az aktív készenléti minimumhoz válassz készenléti műszaktípusokat.", false);
        }
        var limits = limitBinding.hasErrors() ? Map.<Long, Integer>of() : monthlyShiftLimits.configuredLimits();
        if (limitBinding.hasErrors() || !validMonthlyShiftLimits(limits)) {
            return finish(year, month, redirect, "A havi műszakdarab-korlát érvényes műszaktípushoz tartozzon, és 0–31 közötti egész szám legyen.", false);
        }
        var skillCoverage = skillBinding.hasErrors() ? Map.<Long, SkillCoverageSettings>of() : skillMinimums.configuredMinimums();
        if (skillBinding.hasErrors() || skillCoverage.values().stream().anyMatch(setting -> !setting.isValid())
                || skills.findAllById(skillCoverage.keySet()).size() != skillCoverage.size()) {
            return finish(year, month, redirect, "A készségminimumhoz létező készség és 0–1000 közötti egész szám szükséges.", false);
        }
        profile.update(cleaned, rules, triggers);
        if (skillMinimumsSubmitted || skillMinimums.hasValues()) {
            profile.configureSkillMinimums(skillCoverage);
        }
        profile.configureStandby(weekdayStandby, weekendStandby, holidayStandby);
        if (ruleGroupsSubmitted) {
            profile.configureDisabledGroups(disabledGroups == null ? Set.of() : disabledGroups);
        }
        if (monthlyShiftLimitsSubmitted || monthlyShiftLimits.limits() != null) {
            profile.configureMonthlyShiftLimits(limits);
        }
        profiles.save(profile);
        return finish(year, month, redirect, "A szabályprofil mentve.", true);
    }

    private boolean validMonthlyShiftLimits(Map<Long, Integer> limits) {
        if (limits.isEmpty()) return true;
        if (limits.values().stream().anyMatch(count -> count < 0 || count > 31)) return false;
        var selected = shifts.findAllById(limits.keySet());
        return selected.size() == limits.size() && selected.stream().noneMatch(shift -> ScheduleEntry.isRestCode(shift.getCode()));
    }

    public record MonthlyShiftLimitForm(Map<Long, Integer> limits) {
        Map<Long, Integer> configuredLimits() {
            if (limits == null) return Map.of();
            return limits.entrySet().stream().filter(entry -> entry.getValue() != null)
                    .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
        }
    }

    public record SkillMinimumForm(Map<Long, Integer> dailySkills, Map<Long, Integer> daySkills,
                                   Map<Long, Integer> nightSkills) {
        boolean hasValues() {
            return dailySkills != null || daySkills != null || nightSkills != null;
        }

        Map<Long, SkillCoverageSettings> configuredMinimums() {
            var ids = new HashSet<Long>();
            for (var values : java.util.Arrays.asList(dailySkills, daySkills, nightSkills)) {
                if (values != null) ids.addAll(values.keySet());
            }
            return ids.stream().map(id -> Map.entry(id, new SkillCoverageSettings(
                            minimum(dailySkills, id), minimum(daySkills, id), minimum(nightSkills, id))))
                    .filter(entry -> entry.getValue().isEnabled())
                    .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
        }

        private static int minimum(Map<Long, Integer> values, long id) {
            Integer value = values == null ? null : values.get(id);
            return value == null ? 0 : value;
        }
    }

    private boolean validStandby(Set<Long> ids, Integer day, Integer night) {
        if (ids.isEmpty()) return (day == null || day == 0) && (night == null || night == 0);
        var selected = shifts.findAllById(ids);
        return selected.size() == ids.size() && selected.stream().allMatch(com.pufi.scheduler.ShiftType::isStandby);
    }

    private static Set<Long> selectedIds(Set<Long> ids) {
        return ids == null ? Set.of() : ids;
    }

    private String finish(int year, int month, RedirectAttributes redirect, String message, boolean success) {
        redirect.addFlashAttribute(success ? "successMessage" : "errorMessage", message);
        return "redirect:/manage?year=" + year + "&month=" + month + "&section=profiles";
    }
}
