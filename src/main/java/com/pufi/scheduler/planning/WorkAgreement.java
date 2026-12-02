package com.pufi.scheduler.planning;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;
import java.util.UUID;

@Embeddable
public record WorkAgreement(@Column(nullable = false) UUID agreementId,
                            @Column(nullable = false, length = 120) String documentReference,
                            @Column(nullable = false) LocalDate validFrom,
                            LocalDate validUntil,
                            LocalDate revokedFrom,
                            boolean extendedShiftAllowed,
                            boolean elevatedWeeklyHoursAllowed) {

    public static boolean validRegistration(String reference, LocalDate from, LocalDate until,
                                            boolean extendedShift, boolean elevatedHours) {
        return reference != null && !reference.isBlank() && reference.strip().length() <= 120
                && from != null && (until == null || !until.isBefore(from))
                && (extendedShift || elevatedHours);
    }

    public boolean covers(LocalDate first, LocalDate last) {
        return !first.isBefore(validFrom) && (validUntil == null || !last.isAfter(validUntil))
                && (revokedFrom == null || last.isBefore(revokedFrom));
    }

    public boolean canRevokeFrom(LocalDate date) {
        return revokedFrom == null && !date.isBefore(validFrom)
                && (validUntil == null || !date.isAfter(validUntil));
    }

    public WorkAgreement revokeFrom(LocalDate date) {
        return new WorkAgreement(agreementId, documentReference, validFrom, validUntil, date,
                extendedShiftAllowed, elevatedWeeklyHoursAllowed);
    }
}
