package com.pufi.scheduler.planning;

import com.pufi.scheduler.pilot.CpSatPlanner.ConflictRule;
import com.pufi.scheduler.pilot.CpSatPlanner.FixedLimitType;
import com.pufi.scheduler.pilot.CpSatPlanner.StaffingShortage;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/schedule-planning")
public class SchedulePlanningController {

    private static final String TEAM_PREVIEW = SchedulePlanningController.class.getName() + ".teamPreview";
    private final SchedulePlanningService planning;
    private final TeamSchedulePlanningService teamPlanning;

    public SchedulePlanningController(SchedulePlanningService planning, TeamSchedulePlanningService teamPlanning) {
        this.planning = planning;
        this.teamPlanning = teamPlanning;
    }

    @GetMapping("/team-preview")
    public ResponseEntity<TeamPreview> teamPreview(@RequestParam int year, @RequestParam int month,
                                                   @RequestParam long teamId, @RequestParam long profileId,
                                                   HttpServletRequest request) {
        YearMonth selected = validMonth(year, month);
        HttpSession session = request.getSession();
        session.removeAttribute(TEAM_PREVIEW);
        try {
            var preview = teamPlanning.prepare(selected, teamId, profileId);
            UUID token = null;
            if (!preview.suggestions().isEmpty()) {
                session.setAttribute(TEAM_PREVIEW, preview);
                token = preview.token();
            }
            return ResponseEntity.ok(new TeamPreview(token, preview.status().name(),
                    preview.snapshot().unchangedCount(), preview.suggestions(), diagnosticMessage(preview)));
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.ok(new TeamPreview(null, "INVALID_CONFIGURATION", 0, List.of(), invalid.getMessage()));
        }
    }

    @PostMapping("/team-apply")
    public ResponseEntity<Void> teamApply(@RequestBody Acceptance acceptance, HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null || !(session.getAttribute(TEAM_PREVIEW) instanceof TeamSchedulePlanningService.Preview preview)
                || !preview.token().equals(acceptance.token())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }
        session.removeAttribute(TEAM_PREVIEW);
        return teamPlanning.apply(preview) ? ResponseEntity.noContent().build()
                : ResponseEntity.status(HttpStatus.CONFLICT).build();
    }

    private static String diagnosticMessage(TeamSchedulePlanningService.Preview preview) {
        if (preview.staffingShortage() != null) {
            var shortage = preview.staffingShortage();
            String message = shortageMessage(shortage);
            if (preview.snapshot().problem().prohibited().stream().anyMatch(row -> row.date().equals(shortage.date()))) {
                message += " A tervező ezen a napon a megállapodás nélkül maradt 24 órás normál műszakokat kizárta.";
            }
            return message;
        }
        var fixed = preview.fixedLimit();
        if (fixed == null) {
            if (preview.conflictRules().isEmpty()) return null;
            return "Érintett kötelező szabályok: " + preview.conflictRules().stream()
                    .map(SchedulePlanningController::conflictRuleName).collect(Collectors.joining(", ")) + ".";
        }
        var snapshot = preview.snapshot();
        String employee = snapshot.employees().get(Long.valueOf(fixed.employeeId()));
        if (fixed.type() == FixedLimitType.SHIFT_COUNT) {
            String code = snapshot.shifts().get(Long.valueOf(fixed.shiftCode())).code();
            return "%s – %s műszak: %d rögzített, a havi maximum %d."
                    .formatted(employee, code, fixed.used(), fixed.maximum());
        }
        return "%s – rögzített készenlét: %s, a havi maximum %s."
                .formatted(employee, durationText(fixed.used()), durationText(fixed.maximum()));
    }

    private static String conflictRuleName(ConflictRule rule) {
        return switch (rule) {
            case STAFFING -> "nappali vagy éjszakai létszámminimum";
            case OFFICE_STAFFING -> "irodai létszámminimum";
            case STANDBY_STAFFING -> "készenléti létszámminimum";
            case SKILL_COVERAGE -> "készséglefedettség";
            case MONTHLY_STANDBY -> "havi készenléti órakorlát";
            case MONTHLY_WORK -> "havi munkaidőkeret";
            case MONTHLY_SHIFT_COUNT -> "havi műszakdarab-korlát";
            case OFFICE_SHARE -> "havi irodai arány";
            case WEEKLY_WORK -> "heti munkaidő átlaga";
            case WEEKLY_CONTINUOUS_REST -> "egybefüggő heti pihenő";
            case WEEKLY_REST_DAYS -> "heti pihenőnapminimum";
            case MONTHLY_REST_DAYS -> "havi pihenőnapminimum";
            case ELAPSED_REST -> "műszakok közötti pihenő";
            case CONSECUTIVE_REST -> "két egymást követő pihenő";
            case MAXIMUM_SHIFT_DURATION -> "műszakhossz-korlát";
            case AFTER_SHIFT_REST -> "műszak utáni pihenőnapok";
            case MANDATORY_24_HOUR_REST -> "24 órás műszak utáni kötelező pihenő";
            case SUNDAY_REST -> "szabad vasárnapok";
        };
    }

    private static String durationText(long minutes) {
        return minutes % 60 == 0 ? (minutes / 60) + " óra" : "%d óra %d perc".formatted(minutes / 60, minutes % 60);
    }

    private static String shortageMessage(StaffingShortage shortage) {
        String coverage = switch (shortage.coverage()) {
            case DAY -> "nappali létszám";
            case NIGHT -> "éjszakai létszám";
            case OFFICE -> "irodai létszám";
            case STANDBY_DAY -> "nappali készenlét";
            case STANDBY_NIGHT -> "éjszakai készenlét";
            case SKILL -> shortage.skill() + " készség (napi)";
            case SKILL_DAY -> shortage.skill() + " készség (nappal)";
            case SKILL_NIGHT -> shortage.skill() + " készség (éjjel)";
        };
        return "%s – %s: legalább %d fő szükséges, legfeljebb %d fő áll rendelkezésre."
                .formatted(shortage.date(), coverage, shortage.minimum(), shortage.available());
    }

    public record TeamPreview(UUID token, String status, long unchanged,
                              List<TeamSchedulePlanningService.Suggestion> suggestions, String message) {}

    public record Acceptance(UUID token) {}

    @GetMapping("/preview")
    public SchedulePreview preview(@RequestParam int year, @RequestParam int month) {
        return planning.preview(validMonth(year, month));
    }

    @PostMapping("/apply")
    public ResponseEntity<Void> apply(@RequestBody SchedulePreview preview) {
        YearMonth month = validMonth(preview.year(), preview.month());
        if (preview.suggestions() == null || preview.suggestions().isEmpty()
                || preview.suggestions().size() > month.lengthOfMonth()
                || preview.suggestions().stream().anyMatch(row -> row == null || row.shiftTypeId() == null)) {
            return ResponseEntity.badRequest().build();
        }
        return planning.apply(month, preview)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.status(HttpStatus.CONFLICT).build();
    }

    private YearMonth validMonth(int year, int month) {
        if (year < 1 || year > 9999 || month < 1 || month > 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid calendar month");
        }
        return YearMonth.of(year, month);
    }
}
