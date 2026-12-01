package com.pufi.scheduler.planning;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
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
                    preview.snapshot().unchangedCount(), preview.suggestions(), null));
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
