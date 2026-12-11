package com.pufi.scheduler.planning;

import com.pufi.scheduler.ShiftType;
import com.pufi.scheduler.ShiftTypeRepository;
import com.pufi.scheduler.SkillRepository;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

final class PlanningProfileValidation {
    static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("weekdayDay", "Hétköznap nappal"),
            Map.entry("weekdayNight", "Hétköznap éjjel"),
            Map.entry("weekendDay", "Hétvégén nappal"),
            Map.entry("weekendNight", "Hétvégén éjjel"),
            Map.entry("holidayDay", "Ünnepnap nappal"),
            Map.entry("holidayNight", "Ünnepnap éjjel"),
            Map.entry("weekdayOffice", "Irodai minimum hétköznap"),
            Map.entry("weekendOffice", "Irodai minimum hétvégén"),
            Map.entry("holidayOffice", "Irodai minimum ünnepnapon"),
            Map.entry("dailySkills", "Napi készségminimum"),
            Map.entry("daySkills", "Nappali készségminimum"),
            Map.entry("nightSkills", "Éjszakai készségminimum"),
            Map.entry("weekdayStandbyDay", "Nappali minimum"),
            Map.entry("weekdayStandbyNight", "Éjszakai minimum"),
            Map.entry("weekendStandbyDay", "Nappali minimum"),
            Map.entry("weekendStandbyNight", "Éjszakai minimum"),
            Map.entry("holidayStandbyDay", "Nappali minimum"),
            Map.entry("holidayStandbyNight", "Éjszakai minimum"),
            Map.entry("weekdayStandbyShiftIds", "Készenléti műszaktípusok"),
            Map.entry("weekendStandbyShiftIds", "Készenléti műszaktípusok"),
            Map.entry("holidayStandbyShiftIds", "Készenléti műszaktípusok"),
            Map.entry("monthlyStandbyLimitHours", "Maximum órában"),
            Map.entry("workdayHours", "Munkanapra jutó célóra"),
            Map.entry("monthlyWorkShortfallHours", "Megengedett hiány órában"),
            Map.entry("monthlyWorkExcessHours", "Megengedett többlet órában"),
            Map.entry("averageWeeklyWorkHours", "Átlagos heti munkaidő maximuma"),
            Map.entry("elevatedAverageWeeklyWorkHours", "Emelt átlagos heti órakeret"),
            Map.entry("weeklyReferenceStart", "Elszámolási időszak kezdőhónapja"),
            Map.entry("weeklyReferenceMonths", "Heti átlagolási időszak hónapokban"),
            Map.entry("maximumShiftHours", "Maximális névleges műszakhossz"),
            Map.entry("limits", "Havi műszakdarab-maximum"),
            Map.entry("elapsedRestMinutes", "Minimum percben"),
            Map.entry("elapsedRestHours", "Minimum órában"),
            Map.entry("consecutiveRestMinimumHours", "Két egymást követő pihenő minimuma"),
            Map.entry("restAccounting", "Pihenő elszámolási módja"),
            Map.entry("minimumRestDaysPerWeek", "Heti pihenőnapok minimuma"),
            Map.entry("minimumRestDaysPerMonth", "Havi pihenőnapok minimuma"),
            Map.entry("minimumWeeklyRestHours", "Heti egybefüggő pihenő minimuma"),
            Map.entry("averageWeeklyRestHours", "Heti pihenő átlagos minimuma"),
            Map.entry("calendarRestMode", "Mód"),
            Map.entry("calendarRestDays", "Pihenőnapok száma"),
            Map.entry("calendarRestWeight", "Preferencia súlya"),
            Map.entry("restTriggerShiftIds", "Pihenőnapot kiváltó műszakok"),
            Map.entry("sundayRestMode", "Mód"),
            Map.entry("sundayRestMinimum", "Minimum havonta"),
            Map.entry("sundayRestWeight", "Preferencia súlya"),
            Map.entry("officeTargetPercent", "Irodai cél százalékban"),
            Map.entry("officeTolerancePoints", "Megengedett eltérés lefelé százalékpontban"),
            Map.entry("workBalanceHoursWeight", "Munkaórák súlya"),
            Map.entry("workBalanceShiftWeight", "Műszakdarabszám súlya"),
            Map.entry("standbyBalanceHoursWeight", "Készenléti órák súlya"),
            Map.entry("weekendBalanceMonths", "Vizsgált hónapok száma"),
            Map.entry("weekendBalanceHoursWeight", "Hétvégi munkaórák súlya"),
            Map.entry("weekendBalanceShiftWeight", "Hétvégi műszakdarabszám súlya"),
            Map.entry("calendarRestBlocksStandby", "Készenlétet is kizár"),
            Map.entry("standbyPreventsSundayRest", "Készenlét mellett nem szabad a vasárnap"),
            Map.entry("vacationCountsAsSundayRest", "A szabadság szabad vasárnapnak számít"),
            Map.entry("standbyInterruptsWeeklyRest", "Készenlét megszakítja a heti pihenőt"),
            Map.entry("standbyCountsAsRestDay", "Készenléti nap beszámít pihenőnapnak"),
            Map.entry("vacationCountsAsRestDay", "Szabadság beszámít pihenőnapnak"),
            Map.entry("holidayOverridesWeekend", "Ünnepnap élvez elsőbbséget hétvégén"),
            Map.entry("name", "Profilnév"),
            Map.entry("teamId", "Csapat"),
            Map.entry("disabledGroups", "Szabály alkalmazása"),
            Map.entry("id", "Szabályprofil"),
            Map.entry("year", "Év"),
            Map.entry("month", "Hónap"));

    private PlanningProfileValidation() {}

    static void validateRules(PlanningRules rules, PlanningProfileForm form) {
        form.range("weekdayDay", rules.weekdayDay(), 0, 1000);
        form.range("weekdayNight", rules.weekdayNight(), 0, 1000);
        form.range("weekendDay", rules.weekendDay(), 0, 1000);
        form.range("weekendNight", rules.weekendNight(), 0, 1000);
        form.range("holidayDay", rules.holidayDay(), 0, 1000);
        form.range("holidayNight", rules.holidayNight(), 0, 1000);
        form.range("weekdayOffice", rules.weekdayOffice(), 0, 1000);
        form.range("weekendOffice", rules.weekendOffice(), 0, 1000);
        form.range("holidayOffice", rules.holidayOffice(), 0, 1000);
        form.range("weekdayStandbyDay", rules.weekdayStandbyDay(), 0, 1000);
        form.range("weekdayStandbyNight", rules.weekdayStandbyNight(), 0, 1000);
        form.range("weekendStandbyDay", rules.weekendStandbyDay(), 0, 1000);
        form.range("weekendStandbyNight", rules.weekendStandbyNight(), 0, 1000);
        form.range("holidayStandbyDay", rules.holidayStandbyDay(), 0, 1000);
        form.range("holidayStandbyNight", rules.holidayStandbyNight(), 0, 1000);
        form.range("monthlyStandbyLimitHours", rules.monthlyStandbyLimitHours(), 0, 1000);
        form.range("workdayHours", rules.workdayHours(), 1, 24);
        form.range("monthlyWorkShortfallHours", rules.monthlyWorkShortfallHours(), 0, 1000);
        form.range("monthlyWorkExcessHours", rules.monthlyWorkExcessHours(), 0, 1000);
        form.range("averageWeeklyWorkHours", rules.averageWeeklyWorkHours(), 0, 168);
        form.range("elevatedAverageWeeklyWorkHours", rules.elevatedAverageWeeklyWorkHours(), 0, 168);
        form.range("weeklyReferenceMonths", rules.weeklyReferenceMonths(), 1, 12);
        form.range("maximumShiftHours", rules.maximumShiftHours(), 1, 24);
        form.range("elapsedRestMinutes", rules.elapsedRestMinutes(), 0, 1440);
        form.range("consecutiveRestMinimumHours", rules.consecutiveRestMinimumHours(), 1, 48);
        form.range("minimumRestDaysPerWeek", rules.minimumRestDaysPerWeek(), 0, 7);
        form.range("minimumRestDaysPerMonth", rules.minimumRestDaysPerMonth(), 0, 31);
        form.range("minimumWeeklyRestHours", rules.minimumWeeklyRestHours(), 0, 168);
        form.range("averageWeeklyRestHours", rules.averageWeeklyRestHours(), 0, 168);
        form.range("calendarRestDays", rules.calendarRestDays(), 0, 31);
        form.range("calendarRestWeight", rules.calendarRestWeight(), 0, 10000);
        form.range("sundayRestMinimum", rules.sundayRestMinimum(), 0, 5);
        form.range("sundayRestWeight", rules.sundayRestWeight(), 0, 10000);
        form.range("officeTargetPercent", rules.officeTargetPercent(), 1, 100);
        form.range("officeTolerancePoints", rules.officeTolerancePoints(), 0, 100);
        form.range("workBalanceHoursWeight", rules.workBalanceHoursWeight(), 0, 1000);
        form.range("workBalanceShiftWeight", rules.workBalanceShiftWeight(), 0, 1000);
        form.range("standbyBalanceHoursWeight", rules.standbyBalanceHoursWeight(), 0, 1000);
        form.range("weekendBalanceMonths", rules.weekendBalanceMonths(), 1, 12);
        form.range("weekendBalanceHoursWeight", rules.weekendBalanceHoursWeight(), 0, 1000);
        form.range("weekendBalanceShiftWeight", rules.weekendBalanceShiftWeight(), 0, 1000);

        form.require(rules.workdayHours() != null || rules.monthlyWorkShortfallHours() == null
                        && rules.monthlyWorkExcessHours() == null,
                "Eltérés megadásához a munkanapra jutó célóra is szükséges.",
                "workdayHours", "monthlyWorkShortfallHours", "monthlyWorkExcessHours");
        form.require(rules.officeTolerancePoints() == null || rules.officeTargetPercent() != null
                        && rules.officeTolerancePoints() <= rules.officeTargetPercent(),
                "Az eltéréshez célérték szükséges, és az eltérés legfeljebb a célértékkel egyezhet meg.",
                "officeTargetPercent", "officeTolerancePoints");
        form.require(rules.weekendBalanceMonths() != null || !positive(rules.weekendBalanceHoursWeight())
                        && !positive(rules.weekendBalanceShiftWeight()),
                "Pozitív hétvégi súlyhoz add meg a vizsgált hónapok számát.",
                "weekendBalanceMonths", "weekendBalanceHoursWeight", "weekendBalanceShiftWeight");
        form.require(!positive(rules.elevatedAverageWeeklyWorkHours()) || positive(rules.averageWeeklyWorkHours())
                        && rules.elevatedAverageWeeklyWorkHours() > rules.averageWeeklyWorkHours(),
                "Az emelt heti órakerethez pozitív alapkeret kell. Az emelt keret legyen magasabb az alapkeretnél.",
                "averageWeeklyWorkHours", "elevatedAverageWeeklyWorkHours");

        form.require(rules.weeklyReferenceStart() == null || rules.weeklyAnchor() != null,
                "Az elszámolási kezdőhónap érvénytelen.", "weeklyReferenceStart");
        boolean referenceDefined = rules.weeklyAnchor() != null && rules.weeklyReferenceMonths() != null;
        if (rules.weeklyReferenceStart() == null || rules.weeklyAnchor() != null) {
            form.require(!positive(rules.averageWeeklyWorkHours()) || referenceDefined,
                    "A heti órakerethez kezdőhónap és időszakhossz szükséges.",
                    "averageWeeklyWorkHours", "weeklyReferenceStart", "weeklyReferenceMonths");
            form.require(rules.countsRestDays() || referenceDefined
                            || !positive(rules.minimumWeeklyRestHours()) && !positive(rules.averageWeeklyRestHours()),
                    "Az egybefüggő heti pihenőhöz kezdőhónap és időszakhossz szükséges.",
                    "minimumWeeklyRestHours", "averageWeeklyRestHours", "weeklyReferenceStart", "weeklyReferenceMonths");
        }
        validatePolicy(form, rules.calendarRestMode(), rules.calendarRestDays(), rules.calendarRestWeight(),
                "calendarRestMode", "calendarRestDays", "calendarRestWeight");
        validatePolicy(form, rules.sundayRestMode(), rules.sundayRestMinimum(), rules.sundayRestWeight(),
                "sundayRestMode", "sundayRestMinimum", "sundayRestWeight");

        // Seven rest days leave no day for office work, irrespective of how a month classifies dates.
        if (rules.countsRestDays() && Objects.equals(rules.minimumRestDaysPerWeek(), 7)
                && positive(rules.weekdayOffice()) && positive(rules.weekendOffice()) && positive(rules.holidayOffice())) {
            form.require(false, "Hét kötelező pihenőnap egy hét minden napján kizárja az irodai munkát, "
                            + "miközben minden naptípusra pozitív irodai minimum van megadva.",
                    "minimumRestDaysPerWeek", "weekdayOffice", "weekendOffice", "holidayOffice");
        }
    }

    private static void validatePolicy(PlanningProfileForm form, PlanningRules.Mode mode, Integer amount, Integer weight,
                                       String modeField, String amountField, String weightField) {
        form.require(mode != null, "Válassz érvényes módot.", modeField);
        form.require(mode == null || mode == PlanningRules.Mode.OFF || positive(amount),
                "A kiválasztott módhoz pozitív napszám szükséges.", modeField, amountField);
        form.require(mode != PlanningRules.Mode.PREFERRED || positive(weight),
                "Preferencia módban pozitív súly szükséges.", modeField, weightField);
    }

    static void validateTriggers(PlanningProfileForm form, PlanningRules rules, Set<Long> triggers, ShiftTypeRepository shifts) {
        if (!form.active("restTriggerShiftIds")) return;
        form.require(rules.calendarRestMode() == null || rules.calendarRestMode() == PlanningRules.Mode.OFF || !triggers.isEmpty(),
                "A pihenőszabályhoz válassz legalább egy kiváltó műszaktípust.", "calendarRestMode", "restTriggerShiftIds");
        form.require(triggers.isEmpty() || shifts.findAllById(triggers).size() == triggers.size(),
                "A kijelölt műszaktípusok között már nem létező típus van.", "restTriggerShiftIds");
    }

    static void validateStandby(PlanningProfileForm form, ShiftTypeRepository shifts, String dayType,
                                Integer day, Integer night, Set<Long> ids, Integer hourCap, Map<Long, Integer> shiftLimits) {
        String selection = dayType + "StandbyShiftIds";
        if (!form.active(selection)) return;
        String dayField = dayType + "StandbyDay";
        String nightField = dayType + "StandbyNight";
        boolean coverageRequired = positive(day) || positive(night);
        form.require(!coverageRequired || !ids.isEmpty(), "Pozitív minimumhoz válassz készenléti műszaktípust.",
                dayField, nightField, selection);
        if (ids.isEmpty()) return;
        var selected = shifts.findAllById(ids);
        boolean validTypes = selected.size() == ids.size() && selected.stream().allMatch(ShiftType::isStandby);
        form.require(validTypes, "Csak létező készenléti műszaktípus választható.", selection);
        if (!coverageRequired || !validTypes) return;

        if (form.active("limits") && ids.stream().allMatch(id -> Objects.equals(shiftLimits.get(id), 0))) {
            var fields = new java.util.ArrayList<>(List.of(dayField, nightField, selection));
            ids.stream().sorted().map(id -> "limits[" + id + "]").forEach(fields::add);
            form.require(false, "A pozitív minimumhoz kiválasztott összes készenléti műszaktípust kizárja a nulla havi darabkorlát.",
                    fields.toArray(String[]::new));
        }
        if (Objects.equals(hourCap, 0) && selected.stream().allMatch(PlanningProfileValidation::hasPositiveStandbyMinutes)) {
            form.require(false, "A kiválasztott típusok mindegyike pozitív készenléti órát számol el, amit a nulla órakorlát kizár.",
                    dayField, nightField, selection, "monthlyStandbyLimitHours");
        }
    }

    private static boolean hasPositiveStandbyMinutes(ShiftType shift) {
        var details = shift.getPlanningDetails();
        return details != null && details.standbyHours() != null && Math.round(details.standbyHours() * 60) > 0;
    }

    static void validateMonthlyShiftLimits(PlanningProfileForm form, Map<Long, Integer> limits, ShiftTypeRepository shifts) {
        if (!form.active("limits") || limits.isEmpty()) return;
        var allowed = shifts.findAllById(limits.keySet()).stream()
                .filter(shift -> !ScheduleEntry.isRestCode(shift.getCode())).map(ShiftType::getId)
                .collect(java.util.stream.Collectors.toSet());
        limits.forEach((id, count) -> {
            String field = "limits[" + id + "]";
            form.range(field, count, 0, 31);
            form.require(allowed.contains(id), "A darabkorláthoz létező normál vagy készenléti műszaktípus szükséges.", field);
        });
    }

    static void validateSkillMinimums(PlanningProfileForm form, Map<Long, SkillCoverageSettings> minimums, SkillRepository skills) {
        if (!form.active("dailySkills") || minimums.isEmpty()) return;
        var available = skills.findAllById(minimums.keySet()).stream().map(com.pufi.scheduler.Skill::getId)
                .collect(java.util.stream.Collectors.toSet());
        minimums.forEach((id, values) -> {
            String daily = "dailySkills[" + id + "]";
            String day = "daySkills[" + id + "]";
            String night = "nightSkills[" + id + "]";
            form.range(daily, values.daily(), 0, 1000);
            form.range(day, values.day(), 0, 1000);
            form.range(night, values.night(), 0, 1000);
            form.require(available.contains(id), "A készségminimumhoz létező készség szükséges.", daily, day, night);
        });
    }

    private static boolean positive(Integer value) {
        return value != null && value > 0;
    }
}
