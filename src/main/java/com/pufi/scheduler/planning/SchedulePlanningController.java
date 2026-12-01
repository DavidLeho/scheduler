package com.pufi.scheduler.planning;

import java.time.YearMonth;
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

    private final SchedulePlanningService planning;

    public SchedulePlanningController(SchedulePlanningService planning) {
        this.planning = planning;
    }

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
