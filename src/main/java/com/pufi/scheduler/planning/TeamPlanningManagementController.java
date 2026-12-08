package com.pufi.scheduler.planning;

import com.pufi.scheduler.ShiftTypeRepository;
import com.pufi.scheduler.SkillRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.RequestContextUtils;

@Controller
public class TeamPlanningManagementController {
    private static final Logger log = LoggerFactory.getLogger(TeamPlanningManagementController.class);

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
    public Object saveProfile(@RequestParam(required = false) Long id, @RequestParam(required = false) Long teamId,
                              @RequestParam(defaultValue = "") String name,
                              @RequestParam(defaultValue = "false") boolean monthlyShiftLimitsSubmitted,
                              @RequestParam(defaultValue = "false") boolean skillMinimumsSubmitted,
                              @RequestParam(required = false) Set<PlanningRuleGroup> disabledGroups,
                              @RequestParam(defaultValue = "false") boolean ruleGroupsSubmitted,
                              @RequestParam(defaultValue = "false") boolean ruleGroupValuesSubmitted,
                              @RequestParam int year, @RequestParam int month,
                              @RequestHeader(name = "Accept", defaultValue = "") String accept,
                              HttpServletRequest request, HttpServletResponse response, RedirectAttributes redirect) {
        PlanningTeam team = teamId == null ? null : teams.findById(teamId).orElse(null);
        TeamRuleProfile profile = id == null ? new TeamRuleProfile(team) : profiles.findForUpdate(id).orElse(null);
        Set<PlanningRuleGroup> groups = ruleGroupsSubmitted ? disabledGroups == null ? Set.of() : disabledGroups
                : profile == null ? Set.of() : profile.getDisabledGroups();
        boolean json = accept.contains(MediaType.APPLICATION_JSON_VALUE);
        var form = new PlanningProfileForm(request, groups, PlanningProfileValidation.LABELS);

        String cleaned = name.strip();
        form.require(team != null, "Válassz létező csapatot.", "teamId");
        form.require(!cleaned.isEmpty() && cleaned.length() <= 100,
                "Adj meg egy legfeljebb 100 karakteres profilnevet.", "name");
        if (team != null && !cleaned.isEmpty()) {
            boolean duplicate = id == null ? profiles.existsByTeamIdAndNameIgnoreCase(teamId, cleaned)
                    : profiles.existsByTeamIdAndNameIgnoreCaseAndIdNot(teamId, cleaned, id);
            form.require(!duplicate, "Ezen a csapaton belül már van ilyen nevű szabályprofil.", "name");
        }
        form.require(id == null || profile != null && profile.getTeam().getId().equals(teamId),
                "A szabályprofil a kiválasztott csapatnál nem található.", "id", "teamId");

        PlanningRules rules = form.bindRules(profile == null ? null : profile.getRules());
        var triggers = form.shiftIds("restTriggerShiftIds",
                profile == null ? Set.of() : profile.getRestTriggerShiftIds(), ruleGroupValuesSubmitted);
        var weekdayStandby = form.shiftIds("weekdayStandbyShiftIds",
                profile == null ? Set.of() : profile.getWeekdayStandbyShiftIds(), ruleGroupValuesSubmitted);
        var weekendStandby = form.shiftIds("weekendStandbyShiftIds",
                profile == null ? Set.of() : profile.getWeekendStandbyShiftIds(), ruleGroupValuesSubmitted);
        var holidayStandby = form.shiftIds("holidayStandbyShiftIds",
                profile == null ? Set.of() : profile.getHolidayStandbyShiftIds(), ruleGroupValuesSubmitted);

        var limits = form.numbers("limits", profile == null ? Map.of() : profile.getMonthlyShiftLimits(),
                monthlyShiftLimitsSubmitted);
        var skillCoverage = skillMinimums(form, profile, skillMinimumsSubmitted);
        PlanningProfileValidation.validateRules(rules, form);
        PlanningProfileValidation.validateTriggers(form, rules, triggers, shifts);
        PlanningProfileValidation.validateMonthlyShiftLimits(form, limits, shifts);
        PlanningProfileValidation.validateSkillMinimums(form, skillCoverage, skills);
        PlanningProfileValidation.validateStandby(form, shifts, "weekday", rules.weekdayStandbyDay(),
                rules.weekdayStandbyNight(), weekdayStandby, rules.monthlyStandbyLimitHours(), limits);
        PlanningProfileValidation.validateStandby(form, shifts, "weekend", rules.weekendStandbyDay(),
                rules.weekendStandbyNight(), weekendStandby, rules.monthlyStandbyLimitHours(), limits);
        PlanningProfileValidation.validateStandby(form, shifts, "holiday", rules.holidayStandbyDay(),
                rules.holidayStandbyNight(), holidayStandby, rules.monthlyStandbyLimitHours(), limits);

        if (!form.problems().isEmpty()) {
            for (var problem : form.problems()) {
                log.warn("Rule profile save rejected (profileId={}, teamId={}, fields={}): {}", id, teamId,
                        problem.fields().stream().map(PlanningProfileForm.Field::name).toList(), problem.reason());
            }
            if (json) return ResponseEntity.badRequest().body(Map.of("errors", form.problems()));
            return finish(year, month, redirect, "Ellenőrizd a szabályprofil beállításait.", false);
        }

        profile.update(cleaned, rules, triggers);
        profile.configureSkillMinimums(skillCoverage);
        profile.configureStandby(weekdayStandby, weekendStandby, holidayStandby);
        profile.configureDisabledGroups(groups);
        profile.configureMonthlyShiftLimits(limits);
        profiles.saveAndFlush(profile);
        if (json) {
            String destination = profileListPath(year, month);
            RequestContextUtils.getOutputFlashMap(request).put("successMessage", "A szabályprofil mentve.");
            RequestContextUtils.saveOutputFlashMap(destination, request, response);
            return ResponseEntity.ok(Map.of("redirect", destination));
        }
        return finish(year, month, redirect, "A szabályprofil mentve.", true);
    }

    private static Map<Long, SkillCoverageSettings> skillMinimums(PlanningProfileForm form, TeamRuleProfile profile,
                                                                   boolean submitted) {
        var previous = profile == null ? Map.<Long, SkillCoverageSettings>of() : profile.getSkillMinimums();
        var previousDaily = new HashMap<Long, Integer>();
        var previousDay = new HashMap<Long, Integer>();
        var previousNight = new HashMap<Long, Integer>();
        previous.forEach((id, values) -> {
            previousDaily.put(id, values.daily());
            previousDay.put(id, values.day());
            previousNight.put(id, values.night());
        });
        var daily = form.numbers("dailySkills", previousDaily, submitted);
        var day = form.numbers("daySkills", previousDay, submitted);
        var night = form.numbers("nightSkills", previousNight, submitted);
        var ids = new HashSet<>(daily.keySet());
        ids.addAll(day.keySet());
        ids.addAll(night.keySet());
        var minimums = new HashMap<Long, SkillCoverageSettings>();
        for (Long id : ids) {
            var value = new SkillCoverageSettings(daily.getOrDefault(id, 0), day.getOrDefault(id, 0), night.getOrDefault(id, 0));
            if (value.isEnabled()) minimums.put(id, value);
        }
        return minimums;
    }

    private String finish(int year, int month, RedirectAttributes redirect, String message, boolean success) {
        redirect.addFlashAttribute(success ? "successMessage" : "errorMessage", message);
        return "redirect:" + profileListPath(year, month);
    }

    private static String profileListPath(int year, int month) {
        return "/manage?year=" + year + "&month=" + month + "&section=profiles";
    }
}
