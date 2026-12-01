package com.pufi.scheduler.planning;

import com.pufi.scheduler.ShiftTypeRepository;
import java.util.Set;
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

    public TeamPlanningManagementController(PlanningTeamRepository teams, TeamRuleProfileRepository profiles,
                                            ShiftTypeRepository shifts) {
        this.teams = teams;
        this.profiles = profiles;
        this.shifts = shifts;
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
                              @RequestParam(required = false) Set<Long> restTriggerShiftIds,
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
        profile.update(cleaned, rules, triggers);
        profiles.save(profile);
        return finish(year, month, redirect, "A szabályprofil mentve.", true);
    }

    private String finish(int year, int month, RedirectAttributes redirect, String message, boolean success) {
        redirect.addFlashAttribute(success ? "successMessage" : "errorMessage", message);
        return "redirect:/manage?year=" + year + "&month=" + month + "&section=profiles";
    }
}
