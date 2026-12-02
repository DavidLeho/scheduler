package com.pufi.scheduler.planning;

import com.pufi.scheduler.EmployeeRepository;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class WorkAgreementController {
    private final EmployeeRepository employees;

    public WorkAgreementController(EmployeeRepository employees) {
        this.employees = employees;
    }

    @Transactional
    @PostMapping("/employees/agreements")
    public String register(@RequestParam long employeeId, @RequestParam String documentReference,
                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validFrom,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validUntil,
                           @RequestParam(defaultValue = "false") boolean extendedShiftAllowed,
                           @RequestParam(defaultValue = "false") boolean elevatedWeeklyHoursAllowed,
                           @RequestParam int year, @RequestParam int month, RedirectAttributes redirect) {
        if (!WorkAgreement.validRegistration(documentReference, validFrom, validUntil,
                extendedShiftAllowed, elevatedWeeklyHoursAllowed)) {
            return finish(year, month, redirect, "errorMessage", "Ellenőrizd a dokumentumazonosítót, a dátumokat és a jogosultságokat.");
        }
        var employee = employees.findByIdForAssignmentWrite(employeeId).orElse(null);
        if (employee == null) {
            return finish(year, month, redirect, "errorMessage", "A dolgozó nem található.");
        }
        employee.registerAgreement(new WorkAgreement(UUID.randomUUID(), documentReference.strip(), validFrom, validUntil,
                null, extendedShiftAllowed, elevatedWeeklyHoursAllowed));
        return finish(year, month, redirect, "successMessage", "A megállapodás rögzítve.");
    }

    @Transactional
    @PostMapping("/employees/agreements/revoke")
    public String revoke(@RequestParam long employeeId, @RequestParam UUID agreementId,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate revokedFrom,
                         @RequestParam int year, @RequestParam int month, RedirectAttributes redirect) {
        var employee = employees.findByIdForAssignmentWrite(employeeId).orElse(null);
        if (employee == null || !employee.revokeAgreement(agreementId, revokedFrom)) {
            return finish(year, month, redirect, "errorMessage", "A megállapodás ezen a dátumon nem vonható vissza.");
        }
        return finish(year, month, redirect, "successMessage", "A megállapodás visszavonása rögzítve.");
    }

    private String finish(int year, int month, RedirectAttributes redirect, String level, String message) {
        redirect.addFlashAttribute(level, message);
        return "redirect:/manage?year=" + year + "&month=" + month;
    }
}
