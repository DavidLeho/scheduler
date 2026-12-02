package com.pufi.scheduler;

import com.pufi.scheduler.planning.PlanningContext;
import com.pufi.scheduler.planning.ScheduleEntry;
import com.pufi.scheduler.planning.rules.AssignmentRule.Violation;
import com.pufi.scheduler.planning.rules.MandatoryRestRule;
import com.pufi.scheduler.planning.ExtendedShiftEligibility;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import com.pufi.scheduler.planning.PlanningTeam;
import com.pufi.scheduler.planning.PlanningTeamRepository;
import com.pufi.scheduler.planning.TeamRuleProfileRepository;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;


@Controller
public class CalendarController {

    private final EmployeeRepository employeeRepository;
    private final AssignmentRepository assignmentRepository;
    private final SkillRepository skillRepository;
    private final ShiftTypeRepository shiftTypeRepository;
    private final SpecialDayRepository specialDayRepository;
    private final MandatoryRestRule mandatoryRestRule;
    private final PlanningTeamRepository planningTeams;
    private final TeamRuleProfileRepository planningProfiles;

    public CalendarController(
            EmployeeRepository employeeRepository,
            AssignmentRepository assignmentRepository,
            SkillRepository skillRepository,
            ShiftTypeRepository shiftTypeRepository,
            SpecialDayRepository specialDayRepository,
            MandatoryRestRule mandatoryRestRule,
            PlanningTeamRepository planningTeams,
            TeamRuleProfileRepository planningProfiles
    ) {
        this.employeeRepository = employeeRepository;
        this.assignmentRepository = assignmentRepository;
        this.skillRepository = skillRepository;
        this.shiftTypeRepository = shiftTypeRepository;
        this.specialDayRepository = specialDayRepository;
        this.mandatoryRestRule = mandatoryRestRule;
        this.planningTeams = planningTeams;
        this.planningProfiles = planningProfiles;

        if (skillRepository.count() == 0) {
            skillRepository.save(new Skill("A", "entry fragger"));
            skillRepository.save(new Skill("B", "inas"));
            skillRepository.save(new Skill("C", "support"));
            skillRepository.save(new Skill("D", "backup"));
            skillRepository.save(new Skill("E", "joker"));
        }

        if (shiftTypeRepository.count() == 0) {
            shiftTypeRepository.save(new ShiftType("A", 12, false, false, false, "12 órás nappali műszak"));
            shiftTypeRepository.save(new ShiftType("B", 8, true, false, false, "8 órás éjszakai műszak"));
            shiftTypeRepository.save(new ShiftType("C", 12, false, true, true, "12 órás készenléti HO műszak"));
        }

        ensureSpecialShiftTypesExist();

        if (employeeRepository.count() == 0) {
            employeeRepository.save(new Employee("Anna", List.of("A", "B"), 160));
            employeeRepository.save(new Employee("Béla", List.of("A"), 144));
            employeeRepository.save(new Employee("Csaba", List.of("B", "C"), 120));
            employeeRepository.save(new Employee("Éva", List.of("C", "E"), 152));
        }
    }

    @GetMapping("/")
    public String calendar(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month,
            Model model
    ) {
        YearMonth currentYearMonth;

        if (year == null || month == null) {
            currentYearMonth = YearMonth.now();
        } else {
            currentYearMonth = YearMonth.of(year, month);
        }

        int selectedYear = currentYearMonth.getYear();
        int selectedMonth = currentYearMonth.getMonthValue();

        String monthName = currentYearMonth
                .getMonth()
                .getDisplayName(TextStyle.FULL, Locale.forLanguageTag("hu-HU"));

        monthName = monthName.substring(0, 1).toUpperCase() + monthName.substring(1);

        YearMonth previousMonth = currentYearMonth.minusMonths(1);
        YearMonth nextMonth = currentYearMonth.plusMonths(1);

        model.addAttribute("year", selectedYear);
        model.addAttribute("month", selectedMonth);
        model.addAttribute("monthName", monthName);

        model.addAttribute("previousYear", previousMonth.getYear());
        model.addAttribute("previousMonth", previousMonth.getMonthValue());

        model.addAttribute("nextYear", nextMonth.getYear());
        model.addAttribute("nextMonth", nextMonth.getMonthValue());

        model.addAttribute("scheduleDays", createScheduleDays(currentYearMonth));
        model.addAttribute("employees", employeeRepository.findAll());
        model.addAttribute("shiftTypes", shiftTypeRepository.findAll());

        var profiles = planningProfiles.findAllByOrderByTeamNameAscNameAsc();
        model.addAttribute("planningProfiles", profiles);
        model.addAttribute("teamsWithProfiles", profiles.stream().map(profile -> profile.getTeam()).distinct().toList());
        return "calendar";
    }

    @GetMapping("/manage")
    public String manage(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) String section,
            Model model
    ) {
        YearMonth currentYearMonth;

        if (year == null || month == null) {
            currentYearMonth = YearMonth.now();
        } else {
            currentYearMonth = YearMonth.of(year, month);
        }

        model.addAttribute("year", currentYearMonth.getYear());
        model.addAttribute("month", currentYearMonth.getMonthValue());
        model.addAttribute("employees", employeeRepository.findAll());
        model.addAttribute("skills", getSkillNames());
        model.addAttribute("skillObjects", skillRepository.findAll());
        model.addAttribute("shiftTypes", shiftTypeRepository.findAll());
        model.addAttribute("manageableShiftTypes", getManageableShiftTypes());
        model.addAttribute("planningTeams", planningTeams.findAllByOrderByNameAsc());
        if ("profiles".equals(section)) {
            model.addAttribute("planningProfiles", planningProfiles.findAllByOrderByTeamNameAscNameAsc());
        }
        model.addAttribute("section", section != null && Set.of("shifts", "skills", "profiles").contains(section)
                ? section : "employees");

        return "manage";
    }

    @PostMapping("/assignments")
    @ResponseBody
    @Transactional
    public String createOrUpdateAssignment(@RequestBody AssignmentRequest request) {
        // Take locks in the same order as catalog edits: shift type, then employee.
        ShiftType shiftType = shiftTypeRepository.findByIdForScheduling(request.getShiftTypeId()).orElse(null);
        Employee employee = employeeRepository.findByIdForAssignmentWrite(request.getEmployeeId()).orElse(null);

        if (employee == null) {
            return "EMPLOYEE_NOT_FOUND";
        }

        if (shiftType == null) {
            return "SHIFT_TYPE_NOT_FOUND";
        }

        String requestedLayer = normalizeAssignmentLayer(request.getAssignmentLayer());

        if (shiftType.isStandby() && !Assignment.LAYER_STANDBY.equals(requestedLayer)) {
            return "STANDBY_ONLY_ALLOWED_IN_STANDBY_ROW";
        }

        if (!shiftType.isStandby() && !Assignment.LAYER_NORMAL.equals(requestedLayer)) {
            return "NORMAL_ONLY_ALLOWED_IN_NORMAL_ROW";
        }

        LocalDate date = LocalDate.parse(request.getDate());
        var eligibility = ExtendedShiftEligibility.check(employee, shiftType, date);
        if (eligibility != ExtendedShiftEligibility.Result.ALLOWED) return eligibility.name();

        Violation restViolation = findRestConflict(
                employee,
                date,
                requestedLayer,
                shiftType.getCode(),
                shiftType.getHours()
        );

        if (restViolation != null) {
            return restViolation.response();
        }

        Assignment assignment = assignmentRepository
                .findByEmployeeAndAssignmentDateAndAssignmentLayer(
                        employee,
                        request.getDate(),
                        requestedLayer
                )
                .orElse(null);

        if (assignment == null) {
            assignmentRepository.save(new Assignment(
                    employee,
                    request.getDate(),
                    requestedLayer,
                    shiftType
            ));

            return "CREATED";
        }

        assignment.setShiftType(shiftType);
        return "UPDATED";
    }

    @GetMapping("/assignments")
    @ResponseBody
    public List<Assignment> getAssignments() {
        return assignmentRepository.findAll();
    }

    @DeleteMapping("/assignments/month")
    @ResponseBody
    @Transactional
    public int deleteMonthAssignments(@RequestParam int year, @RequestParam int month) {
        if (year < 1 || year > 9999 || month < 1 || month > 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid calendar month");
        }
        YearMonth selectedMonth = YearMonth.of(year, month);
        List<String> dates = selectedMonth.atDay(1).datesUntil(selectedMonth.atEndOfMonth().plusDays(1))
                .map(LocalDate::toString).toList();

        // Use the same employee lock order as bulk planning before removing the month's rows.
        employeeRepository.findAll().stream().map(Employee::getId).sorted()
                .forEach(employeeRepository::findByIdForAssignmentWrite);
        return assignmentRepository.deleteForDates(dates);
    }

    @DeleteMapping("/assignments")
    @ResponseBody
    @Transactional
    public String deleteAssignment(
            @RequestParam Long employeeId,
            @RequestParam String date,
            @RequestParam(required = false) String assignmentLayer
    ) {
        Employee employee = employeeRepository.findByIdForAssignmentWrite(employeeId).orElse(null);

        if (employee == null) {
            return "EMPLOYEE_NOT_FOUND";
        }

        String normalizedLayer = normalizeAssignmentLayer(assignmentLayer);

        Assignment assignment = assignmentRepository
                .findByEmployeeAndAssignmentDateAndAssignmentLayer(
                        employee,
                        date,
                        normalizedLayer
                )
                .orElse(null);

        if (assignment == null) {
            return "NOT_FOUND";
        }

        assignmentRepository.delete(assignment);

        return "OK";
    }

    @PostMapping("/special-days/toggle-holiday")
    @ResponseBody
    public String toggleHoliday(@RequestBody SpecialDayRequest request) {
        LocalDate date = LocalDate.parse(request.getDate());
        String dateText = date.toString();

        SpecialDay specialDay = specialDayRepository
                .findBySpecialDate(dateText)
                .orElse(new SpecialDay(dateText, "", SpecialDay.TYPE_NORMAL));

        if (specialDay.isHoliday()) {
            specialDay.setDayType(SpecialDay.TYPE_NORMAL);
            specialDay.setName("");
        } else {
            String holidayName = HolidayDefaults
                    .getFixedHolidayName(date)
                    .orElse("Egyedi piros betűs nap");

            specialDay.setDayType(SpecialDay.TYPE_HOLIDAY);
            specialDay.setName(holidayName);
        }

        specialDayRepository.save(specialDay);

        return "OK";
    }

    @PostMapping("/employees")
    public String addEmployee(
            @RequestParam String name,
            @RequestParam(required = false) List<String> selectedSkills,
            @RequestParam(required = false) Long teamId,
            @RequestParam(required = false) Set<Long> eligibleShiftIds,
            @RequestParam(defaultValue = "false") boolean standbyEligible,
            @RequestParam Integer vacationHours,
            @RequestParam Integer year,
            @RequestParam Integer month,
            RedirectAttributes redirectAttributes
    ) {
        String cleanedName = name.trim();

        if (cleanedName.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "A dolgozó neve nem lehet üres.");
            return redirectToManage(year, month);
        }

        if (employeeRepository.existsByNameIgnoreCase(cleanedName)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Már létezik ilyen nevű dolgozó: " + cleanedName);
            return redirectToManage(year, month);
        }

        if (vacationHours < 0) {
            redirectAttributes.addFlashAttribute("errorMessage", "A szabadság óraszáma nem lehet negatív.");
            return redirectToManage(year, month);
        }

        if (selectedSkills == null) {
            selectedSkills = new ArrayList<>();
        }

        Employee employee = new Employee(cleanedName, selectedSkills, vacationHours);
        if (!configurePlanning(employee, teamId, eligibleShiftIds, standbyEligible, redirectAttributes)) {
            return redirectToManage(year, month);
        }
        employeeRepository.save(employee);

        redirectAttributes.addFlashAttribute("successMessage", "Dolgozó sikeresen hozzáadva: " + cleanedName);

        return redirectToManage(year, month);
    }

    @PostMapping("/employees/update")
    public String updateEmployee(
            @RequestParam Long id,
            @RequestParam String name,
            @RequestParam(required = false) List<String> selectedSkills,
            @RequestParam(required = false) Long teamId,
            @RequestParam(required = false) Set<Long> eligibleShiftIds,
            @RequestParam(defaultValue = "false") boolean standbyEligible,
            @RequestParam Integer vacationHours,
            @RequestParam Integer year,
            @RequestParam Integer month,
            RedirectAttributes redirectAttributes
    ) {
        Employee employee = employeeRepository.findById(id).orElse(null);

        if (employee == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Nem található a módosítandó dolgozó.");
            return redirectToManage(year, month);
        }

        String cleanedName = name.trim();

        if (cleanedName.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "A dolgozó neve nem lehet üres.");
            return redirectToManage(year, month);
        }

        if (employeeRepository.existsByNameIgnoreCaseAndIdNot(cleanedName, id)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Már létezik ilyen nevű dolgozó: " + cleanedName);
            return redirectToManage(year, month);
        }

        if (vacationHours < 0) {
            redirectAttributes.addFlashAttribute("errorMessage", "A szabadság óraszáma nem lehet negatív.");
            return redirectToManage(year, month);
        }

        if (selectedSkills == null) {
            selectedSkills = new ArrayList<>();
        }

        if (!configurePlanning(employee, teamId, eligibleShiftIds, standbyEligible, redirectAttributes)) {
            return redirectToManage(year, month);
        }
        employee.setName(cleanedName);
        employee.setVacationHours(vacationHours);
        employee.setSkills(selectedSkills);

        employeeRepository.save(employee);

        redirectAttributes.addFlashAttribute("successMessage", "Dolgozó sikeresen módosítva: " + cleanedName);

        return redirectToManage(year, month);
    }

    private boolean configurePlanning(Employee employee, Long teamId, Set<Long> eligibleShiftIds,
                                      boolean standbyEligible, RedirectAttributes redirect) {
        if (teamId == null) {
            return true;
        }
        PlanningTeam team = teamId == 0 ? null : planningTeams.findById(teamId).orElse(null);
        Set<Long> eligible = eligibleShiftIds == null ? Set.of() : eligibleShiftIds;
        if ((teamId != 0 && team == null) || shiftTypeRepository.findAllById(eligible).size() != eligible.size()) {
            redirect.addFlashAttribute("errorMessage", "A kiválasztott csapat vagy műszaktípus nem található.");
            return false;
        }
        employee.configurePlanning(team, eligible, standbyEligible);
        return true;
    }

    @PostMapping("/employees/delete")
    public String deleteEmployee(
            @RequestParam Long id,
            @RequestParam Integer year,
            @RequestParam Integer month,
            RedirectAttributes redirectAttributes
    ) {
        Employee employee = employeeRepository.findById(id).orElse(null);

        if (employee == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Nem található a törlendő dolgozó.");
            return redirectToManage(year, month);
        }

        String employeeName = employee.getName();

        List<Assignment> assignmentsToDelete = assignmentRepository.findByEmployee(employee);
        assignmentRepository.deleteAll(assignmentsToDelete);

        employeeRepository.delete(employee);

        redirectAttributes.addFlashAttribute("successMessage", "Dolgozó törölve: " + employeeName);

        return redirectToManage(year, month);
    }

    @PostMapping("/shift-types")
    public String addShiftType(
            @RequestParam String code,
            @RequestParam Double hours,
            @RequestParam(required = false) String night,
            @RequestParam(required = false) String standby,
            @RequestParam(required = false) String homeOffice,
            @RequestParam(required = false) String description,
            @RequestParam Integer year,
            @RequestParam Integer month,
            @ModelAttribute ShiftPlanningDetails planningDetails,
            BindingResult planningBinding,
            RedirectAttributes redirectAttributes
    ) {
        String cleanedCode = code.trim().toUpperCase();

        if (cleanedCode.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "A műszak kódja nem lehet üres.");
            return redirectToManage(year, month) + "&section=shifts";
        }

        if (shiftTypeRepository.existsByCodeIgnoreCase(cleanedCode)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Már létezik ilyen műszak kód: " + cleanedCode);
            return redirectToManage(year, month) + "&section=shifts";
        }

        if (hours == null || hours < 0) {
            redirectAttributes.addFlashAttribute("errorMessage", "A műszak óraszáma nem lehet negatív.");
            return redirectToManage(year, month) + "&section=shifts";
        }

        String cleanedDescription = "";

        if (description != null) {
            cleanedDescription = description.trim();
        }

        if (!validateShiftPlanningDetails(planningDetails, planningBinding, redirectAttributes)) {
            return redirectToManage(year, month) + "&section=shifts";
        }

        ShiftType shiftType = new ShiftType(
                cleanedCode,
                hours,
                night != null,
                standby != null,
                homeOffice != null,
                cleanedDescription
        );

        shiftType.setPlanningDetails(planningDetails.isEmpty() ? null : planningDetails);
        shiftTypeRepository.save(shiftType);

        redirectAttributes.addFlashAttribute("successMessage", "Műszak sikeresen hozzáadva: " + cleanedCode);

        return redirectToManage(year, month) + "&section=shifts";
    }

    @PostMapping("/shift-types/update")
    @Transactional
    public String updateShiftType(
            @RequestParam Long id,
            @RequestParam String code,
            @RequestParam Double hours,
            @RequestParam(required = false) String night,
            @RequestParam(required = false) String standby,
            @RequestParam(required = false) String homeOffice,
            @RequestParam(required = false) String description,
            @RequestParam Integer year,
            @RequestParam Integer month,
            @RequestParam(required = false) Boolean planningFieldsSubmitted,
            @ModelAttribute ShiftPlanningDetails planningDetails,
            BindingResult planningBinding,
            RedirectAttributes redirectAttributes
    ) {
        ShiftType shiftType = shiftTypeRepository.findByIdForScheduling(id).orElse(null);

        if (shiftType == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Nem található a módosítandó műszak.");
            return redirectToManage(year, month) + "&section=shifts";
        }

        if (isSpecialShiftType(shiftType.getCode())) {
            redirectAttributes.addFlashAttribute(
                    "errorMessage",
                    "Ez egy rendszer műszak, nem módosítható: " + shiftType.getCode()
            );
            return redirectToManage(year, month) + "&section=shifts";
        }

        String cleanedCode = code.trim().toUpperCase();

        if (cleanedCode.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "A műszak kódja nem lehet üres.");
            return redirectToManage(year, month) + "&section=shifts";
        }

        if (shiftTypeRepository.existsByCodeIgnoreCaseAndIdNot(cleanedCode, id)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Már létezik ilyen műszak kód: " + cleanedCode);
            return redirectToManage(year, month) + "&section=shifts";
        }

        if (hours == null || hours < 0) {
            redirectAttributes.addFlashAttribute("errorMessage", "A műszak óraszáma nem lehet negatív.");
            return redirectToManage(year, month) + "&section=shifts";
        }

        String cleanedDescription = "";

        if (description != null) {
            cleanedDescription = description.trim();
        }

        if (!validateShiftPlanningDetails(planningDetails, planningBinding, redirectAttributes)) {
            return redirectToManage(year, month) + "&section=shifts";
        }

        if (Double.compare(hours, 24) == 0 && Double.compare(shiftType.getHours(), 24) != 0) {
            String conflict = findRestViolationForShiftTypeUpdate(shiftType);
            if (conflict != null) {
                redirectAttributes.addFlashAttribute("errorMessage",
                        "A műszaktípus nem állítható 24 órásra. " + conflict);
                return redirectToManage(year, month) + "&section=shifts";
            }
        }

        var proposed = new ShiftType(cleanedCode, hours, night != null, standby != null, homeOffice != null, cleanedDescription);
        boolean replaceDetails = Boolean.TRUE.equals(planningFieldsSubmitted) || !planningDetails.isEmpty();
        proposed.setPlanningDetails(replaceDetails
                ? (planningDetails.isEmpty() ? null : planningDetails) : shiftType.getPlanningDetails());
        if (ExtendedShiftEligibility.requiresAgreement(proposed)
                && (!ExtendedShiftEligibility.requiresAgreement(shiftType)
                || ExtendedShiftEligibility.coversNextDate(proposed) && !ExtendedShiftEligibility.coversNextDate(shiftType))) {
            String ineligible = findIneligibleExtendedAssignment(shiftType, proposed);
            if (ineligible != null) {
                redirectAttributes.addFlashAttribute("errorMessage",
                        "A módosítás után egy rögzített 24 órás normál műszak nem lenne engedélyezett: " + ineligible);
                return redirectToManage(year, month) + "&section=shifts";
            }
        }

        shiftType.setCode(cleanedCode);
        shiftType.setHours(hours);
        shiftType.setNight(night != null);
        shiftType.setStandby(standby != null);
        shiftType.setHomeOffice(homeOffice != null);
        shiftType.setDescription(cleanedDescription);
        // Older form clients can still update the original fields without clearing planning details.
        if (replaceDetails) {
            shiftType.setPlanningDetails(proposed.getPlanningDetails());
        }

        shiftTypeRepository.save(shiftType);

        redirectAttributes.addFlashAttribute("successMessage", "Műszak sikeresen módosítva: " + cleanedCode);

        return redirectToManage(year, month) + "&section=shifts";
    }

    private boolean validateShiftPlanningDetails(ShiftPlanningDetails details, BindingResult binding,
                                                 RedirectAttributes redirectAttributes) {
        String message = binding.hasErrors() ? "Ellenőrizd a tervezési időpontokat és óraszámokat."
                : details.validationMessage();
        if (message != null) {
            redirectAttributes.addFlashAttribute("errorMessage", message);
            return false;
        }
        return true;
    }

    @PostMapping("/shift-types/delete")
    public String deleteShiftType(
            @RequestParam Long id,
            @RequestParam Integer year,
            @RequestParam Integer month,
            RedirectAttributes redirectAttributes
    ) {
        ShiftType shiftType = shiftTypeRepository.findById(id).orElse(null);

        if (shiftType == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Nem található a törlendő műszak.");
            return redirectToManage(year, month) + "&section=shifts";
        }

        String code = shiftType.getCode();

        if (isSpecialShiftType(code)) {
            redirectAttributes.addFlashAttribute(
                    "errorMessage",
                    "Ez egy rendszer műszak, nem törölhető: " + code
            );
            return redirectToManage(year, month) + "&section=shifts";
        }

        boolean usedInAssignments = assignmentRepository.findAll()
                .stream()
                .anyMatch(assignment -> assignment.getShiftTypeId() != null
                        && assignment.getShiftTypeId().equals(id));

        if (usedInAssignments) {
            redirectAttributes.addFlashAttribute(
                    "errorMessage",
                    "A műszak nem törölhető, mert már van hozzá beosztás: " + code
            );
            return redirectToManage(year, month) + "&section=shifts";
        }

        shiftTypeRepository.delete(shiftType);

        redirectAttributes.addFlashAttribute("successMessage", "Műszak törölve: " + code);

        return redirectToManage(year, month) + "&section=shifts";
    }

    @PostMapping("/skills")
    public String addSkill(
            @RequestParam String skillName,
            @RequestParam(required = false) String skillDescription,
            @RequestParam Integer year,
            @RequestParam Integer month,
            RedirectAttributes redirectAttributes
    ) {
        String cleanedSkillName = skillName.trim();

        if (cleanedSkillName.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "A skill neve nem lehet üres.");
            return redirectToManage(year, month) + "&section=skills";
        }

        if (skillRepository.existsByName(cleanedSkillName)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Már létezik ilyen skill: " + cleanedSkillName);
            return redirectToManage(year, month) + "&section=skills";
        }

        String cleanedDescription = "";

        if (skillDescription != null) {
            cleanedDescription = skillDescription.trim();
        }

        skillRepository.save(new Skill(cleanedSkillName, cleanedDescription));

        redirectAttributes.addFlashAttribute("successMessage", "Skill sikeresen hozzáadva: " + cleanedSkillName);

        return redirectToManage(year, month) + "&section=skills";
    }

    @PostMapping("/skills/description")
    public String updateSkillDescription(
            @RequestParam Long id,
            @RequestParam String skillDescription,
            @RequestParam Integer year,
            @RequestParam Integer month,
            RedirectAttributes redirectAttributes
    ) {
        Skill skill = skillRepository.findById(id).orElse(null);

        if (skill == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Nem található a módosítandó skill.");
            return redirectToManage(year, month) + "&section=skills";
        }

        skill.setDescription(skillDescription.trim());
        skillRepository.save(skill);

        redirectAttributes.addFlashAttribute("successMessage", "Skill leírás módosítva: " + skill.getName());

        return redirectToManage(year, month) + "&section=skills";
    }

    @PostMapping("/skills/delete")
    public String deleteSkill(
            @RequestParam String skillName,
            @RequestParam Integer year,
            @RequestParam Integer month,
            RedirectAttributes redirectAttributes
    ) {
        Skill skill = skillRepository.findByName(skillName).orElse(null);

        if (skill == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Nem található a törlendő skill: " + skillName);
            return redirectToManage(year, month) + "&section=skills";
        }

        skillRepository.delete(skill);

        List<Employee> allEmployees = employeeRepository.findAll();

        for (Employee employee : allEmployees) {
            employee.removeSkill(skillName);
            employeeRepository.save(employee);
        }

        redirectAttributes.addFlashAttribute("successMessage", "Skill törölve: " + skillName);

        return redirectToManage(year, month) + "&section=skills";
    }

    private void ensureSpecialShiftTypesExist() {
        ShiftType vacationShift = shiftTypeRepository.findByCodeIgnoreCase("SZ").orElse(null);

        if (vacationShift == null) {
            shiftTypeRepository.save(new ShiftType("SZ", 8, false, false, false, "Szabadság"));
        } else {
            vacationShift.setHours(8);
            vacationShift.setNight(false);
            vacationShift.setStandby(false);
            vacationShift.setHomeOffice(false);
            vacationShift.setDescription("Szabadság");
            shiftTypeRepository.save(vacationShift);
        }

        ShiftType unavailableShift = shiftTypeRepository.findByCodeIgnoreCase("-").orElse(null);

        if (unavailableShift == null) {
            shiftTypeRepository.save(new ShiftType("-", 0, false, false, false, "Nem szeretne dolgozni"));
        } else {
            unavailableShift.setHours(0);
            unavailableShift.setNight(false);
            unavailableShift.setStandby(false);
            unavailableShift.setHomeOffice(false);
            unavailableShift.setDescription("Nem szeretne dolgozni");
            shiftTypeRepository.save(unavailableShift);
        }
    }

    private String normalizeAssignmentLayer(String assignmentLayer) {
        if (Assignment.LAYER_STANDBY.equalsIgnoreCase(assignmentLayer)) {
            return Assignment.LAYER_STANDBY;
        }

        return Assignment.LAYER_NORMAL;
    }

    private List<ScheduleDay> createScheduleDays(YearMonth currentYearMonth) {
        List<LocalDate> dates = new ArrayList<>();

        LocalDate firstDayOfMonth = currentYearMonth.atDay(1);

        for (int i = 2; i >= 1; i--) {
            dates.add(firstDayOfMonth.minusDays(i));
        }

        for (int day = 1; day <= currentYearMonth.lengthOfMonth(); day++) {
            dates.add(currentYearMonth.atDay(day));
        }

        ensureFixedSpecialDaysExist(dates);

        List<String> dateTexts = dates
                .stream()
                .map(LocalDate::toString)
                .toList();

        Map<String, SpecialDay> specialDayMap = new HashMap<>();

        for (SpecialDay specialDay : specialDayRepository.findBySpecialDateIn(dateTexts)) {
            specialDayMap.put(specialDay.getSpecialDate(), specialDay);
        }

        List<ScheduleDay> scheduleDays = new ArrayList<>();

        for (LocalDate date : dates) {
            boolean currentMonth = YearMonth.from(date).equals(currentYearMonth);
            SpecialDay specialDay = specialDayMap.get(date.toString());

            scheduleDays.add(new ScheduleDay(date, currentMonth, specialDay));
        }

        return scheduleDays;
    }

    private void ensureFixedSpecialDaysExist(List<LocalDate> dates) {
        Set<Integer> years = new HashSet<>();

        for (LocalDate date : dates) {
            years.add(date.getYear());
        }

        for (Integer year : years) {
            Map<LocalDate, String> fixedHolidays = HolidayDefaults.getFixedHolidaysForYear(year);

            for (Map.Entry<LocalDate, String> holiday : fixedHolidays.entrySet()) {
                String dateText = holiday.getKey().toString();

                boolean alreadyExists = specialDayRepository
                        .findBySpecialDate(dateText)
                        .isPresent();

                if (!alreadyExists) {
                    specialDayRepository.save(new SpecialDay(
                            dateText,
                            holiday.getValue(),
                            SpecialDay.TYPE_HOLIDAY
                    ));
                }
            }
        }
    }

    private String redirectToManage(Integer year, Integer month) {
        return "redirect:/manage?year=" + year + "&month=" + month;
    }

    private List<ShiftType> getManageableShiftTypes() {
        return shiftTypeRepository.findAll()
                .stream()
                .filter(shiftType -> !isSpecialShiftType(shiftType.getCode()))
                .toList();
    }

    private boolean isSpecialShiftType(String code) {
        return ScheduleEntry.isRestCode(code);
    }

    private List<String> getSkillNames() {
        return skillRepository.findAll()
                .stream()
                .map(Skill::getName)
                .toList();
    }

    private Violation findRestConflict(Employee employee, LocalDate date, String layer, String code, double hours) {
        ScheduleEntry candidate = new ScheduleEntry(employee.getId(), date, layer, code, hours);
        if (candidate.isRestMarker()) {
            return null;
        }

        int contextDays = MandatoryRestRule.REST_DAYS;
        LocalDate end = candidate.isTwentyFourHours() ? date.plusDays(contextDays + 1) : date;
        List<String> dates = date.minusDays(contextDays).datesUntil(end)
                .filter(day -> !day.equals(date))
                .map(LocalDate::toString).toList();
        PlanningContext context = PlanningContext.fromAssignments(
                assignmentRepository.findByEmployeeAndAssignmentDateInOrderByAssignmentDateAscAssignmentLayerAsc(
                        employee, dates
                )
        );
        return mandatoryRestRule.check(context, candidate).orElse(null);
    }

    private String findIneligibleExtendedAssignment(ShiftType current, ShiftType proposed) {
        var assignments = assignmentRepository.findByShiftType(current).stream()
                .filter(row -> Assignment.LAYER_NORMAL.equals(row.getAssignmentLayer()) && row.getEmployeeId() != null)
                .sorted(java.util.Comparator.comparing(Assignment::getEmployeeId)).toList();
        for (Assignment row : assignments) {
            var employee = employeeRepository.findByIdForAssignmentWrite(row.getEmployeeId()).orElse(null);
            if (employee != null && ExtendedShiftEligibility.check(employee, current.getId(), proposed, LocalDate.parse(row.getDate()))
                    != ExtendedShiftEligibility.Result.ALLOWED) {
                return employee.getName() + " (" + row.getDate() + ").";
            }
        }
        return null;
    }

    private String findRestViolationForShiftTypeUpdate(ShiftType shiftType) {
        // Hold the shift-type lock while gathering affected employees so no new uses can slip in.
        List<Long> employeeIds = assignmentRepository.findByShiftType(shiftType).stream()
                .map(Assignment::getEmployeeId)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
        Map<Long, Employee> employees = new HashMap<>();
        for (Long employeeId : employeeIds) {
            employeeRepository.findByIdForAssignmentWrite(employeeId)
                    .ifPresent(employee -> employees.put(employeeId, employee));
        }

        for (Assignment assignment : assignmentRepository.findByShiftType(shiftType)) {
            Employee employee = employees.get(assignment.getEmployeeId());
            if (employee == null) {
                continue;
            }

            Violation conflict = findRestConflict(employee, LocalDate.parse(assignment.getDate()),
                    assignment.getAssignmentLayer(), shiftType.getCode(), 24);
            if (conflict != null) {
                return employee.getName() + " (" + assignment.getDate() + "): ütköző beosztás "
                        + conflict.date() + " napján, a "
                        + (Assignment.LAYER_STANDBY.equals(conflict.layer())
                                ? "készenléti" : "normál") + " sorban.";
            }
        }

        return null;
    }

}
