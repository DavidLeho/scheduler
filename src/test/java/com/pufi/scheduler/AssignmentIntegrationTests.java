package com.pufi.scheduler;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

import com.pufi.scheduler.planning.WorkAgreement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.pufi.scheduler.Assignment.LAYER_NORMAL;
import static com.pufi.scheduler.Assignment.LAYER_STANDBY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:scheduler-test",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class AssignmentIntegrationTests {

    private static final String LAST_DAY_OF_MONTH = "2026-11-30";
    private static final String FIRST_DAY_OF_NEXT_MONTH = "2026-12-01";
    private static final String SECOND_DAY_OF_NEXT_MONTH = "2026-12-02";

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private EmployeeRepository employees;
    @Autowired
    private ShiftTypeRepository shiftTypes;
    @Autowired
    private AssignmentRepository assignments;

    private MockMvc mvc;
    private Employee employee;
    private ShiftType normal;
    private ShiftType alternate;
    private ShiftType standby;
    private ShiftType twentyFourHours;
    private ShiftType unavailable;
    private ShiftType vacation;

    @BeforeEach
    void setUp() {
        mvc = webAppContextSetup(context).build();
        employee = employees.save(new Employee("Test employee", List.of(), 0));
        normal = shift("NORMAL", 8, false);
        alternate = shift("ALTERNATE", 12, false);
        standby = shift("STANDBY", 8, true);
        twentyFourHours = shift("24H", 24, false);
        unavailable = shiftTypes.findByCodeIgnoreCase("-").orElseThrow();
        vacation = shiftTypes.findByCodeIgnoreCase("SZ").orElseThrow();
    }

    @Test
    void storesPlanningDetailsSeparatelyAndPreservesThemOnLegacyUpdates() throws Exception {
        String code = "PLANNING";
        mvc.perform(post("/shift-types")
                        .param("code", code).param("hours", "24").param("standby", "on")
                        .param("startTime", "08:00").param("endTime", "08:00").param("endsNextDay", "true")
                        .param("creditedWorkHours", "0").param("standbyHours", "24")
                        .param("countsTowardDayStaffing", "false").param("countsTowardNightStaffing", "true")
                        .param("year", "2026").param("month", "11"))
                .andExpect(flash().attributeExists("successMessage"));

        ShiftType saved = shiftTypes.findByCodeIgnoreCase(code).orElseThrow();
        ShiftPlanningDetails details = saved.getPlanningDetails();
        assertEquals(24, saved.getHours());
        assertEquals(0.0, details.creditedWorkHours());
        assertEquals(24.0, details.standbyHours());
        assertEquals(java.time.LocalTime.of(8, 0), details.startTime());
        assertEquals(java.time.LocalTime.of(8, 0), details.endTime());
        assertEquals(true, details.endsNextDay());
        assertEquals(false, details.countsTowardDayStaffing());
        assertEquals(true, details.countsTowardNightStaffing());

        mvc.perform(post("/shift-types/update").param("id", saved.getId().toString())
                        .param("code", code).param("hours", "24").param("standby", "on")
                        .param("year", "2026").param("month", "11"))
                .andExpect(flash().attributeExists("successMessage"));
        assertEquals(details, shiftTypes.findById(saved.getId()).orElseThrow().getPlanningDetails());

        mvc.perform(post("/shift-types/update").param("id", saved.getId().toString())
                        .param("code", code).param("hours", "24").param("standby", "on")
                        .param("startTime", "08:00").param("endTime", "08:00").param("endsNextDay", "false")
                        .param("year", "2026").param("month", "11"))
                .andExpect(flash().attributeExists("errorMessage"));
        assertEquals(details, shiftTypes.findById(saved.getId()).orElseThrow().getPlanningDetails());
    }

    @Test
    void updatesNormalAssignmentInPlaceAndKeepsStandbySeparate() throws Exception {
        save(LAST_DAY_OF_MONTH, LAYER_NORMAL, normal, "CREATED");
        save(LAST_DAY_OF_MONTH, LAYER_STANDBY, standby, "CREATED");
        Long normalId = assignment(LAST_DAY_OF_MONTH, LAYER_NORMAL).getId();
        Long standbyId = assignment(LAST_DAY_OF_MONTH, LAYER_STANDBY).getId();

        save(LAST_DAY_OF_MONTH, LAYER_NORMAL, alternate, "UPDATED");

        Assignment updated = assignment(LAST_DAY_OF_MONTH, LAYER_NORMAL);
        assertEquals(normalId, updated.getId());
        assertEquals(alternate.getId(), updated.getShiftTypeId());
        assertEquals(standbyId, assignment(LAST_DAY_OF_MONTH, LAYER_STANDBY).getId());
        assertEquals(standby.getId(), assignment(LAST_DAY_OF_MONTH, LAYER_STANDBY).getShiftTypeId());

        remove(LAST_DAY_OF_MONTH, LAYER_STANDBY);

        assertEquals(normalId, assignment(LAST_DAY_OF_MONTH, LAYER_NORMAL).getId());
        assertEquals(1, assignments.findByEmployee(employee).size());
    }

    @Test
    void rejectsShiftTypesInTheWrongLayer() throws Exception {
        save(LAST_DAY_OF_MONTH, LAYER_NORMAL, standby, "STANDBY_ONLY_ALLOWED_IN_STANDBY_ROW");
        save(LAST_DAY_OF_MONTH, LAYER_STANDBY, normal, "NORMAL_ONLY_ALLOWED_IN_NORMAL_ROW");
        assertTrue(assignments.findByEmployee(employee).isEmpty());
    }

    @Test
    void protectsBothDaysOfTheNextMonthAndUnlocksAfterShortening() throws Exception {
        authorizeExtendedShift(twentyFourHours);
        save(LAST_DAY_OF_MONTH, LAYER_NORMAL, twentyFourHours, "CREATED");

        for (String date : List.of(FIRST_DAY_OF_NEXT_MONTH, SECOND_DAY_OF_NEXT_MONTH)) {
            save(date, LAYER_NORMAL, normal, "REST_REQUIRED_AFTER_24H|2026-11-30|NORMAL");
            save(date, LAYER_STANDBY, standby, "REST_REQUIRED_AFTER_24H|2026-11-30|NORMAL");
        }
        save(FIRST_DAY_OF_NEXT_MONTH, LAYER_NORMAL, unavailable, "CREATED");
        save(SECOND_DAY_OF_NEXT_MONTH, LAYER_NORMAL, vacation, "CREATED");

        assertEquals(unavailable.getId(), assignment(FIRST_DAY_OF_NEXT_MONTH, LAYER_NORMAL).getShiftTypeId());
        assertEquals(vacation.getId(), assignment(SECOND_DAY_OF_NEXT_MONTH, LAYER_NORMAL).getShiftTypeId());
        save(LAST_DAY_OF_MONTH, LAYER_NORMAL, normal, "UPDATED");
        save(FIRST_DAY_OF_NEXT_MONTH, LAYER_NORMAL, normal, "UPDATED");
        save(SECOND_DAY_OF_NEXT_MONTH, LAYER_STANDBY, standby, "CREATED");
    }

    @Test
    void rejectsUpdatingToTwentyFourHoursWhenTheNextMonthAlreadyHasWork() throws Exception {
        authorizeExtendedShift(twentyFourHours);
        save(LAST_DAY_OF_MONTH, LAYER_NORMAL, normal, "CREATED");
        save(FIRST_DAY_OF_NEXT_MONTH, LAYER_NORMAL, normal, "CREATED");
        save(LAST_DAY_OF_MONTH, LAYER_NORMAL, twentyFourHours, "REST_CONFLICT_AFTER_24H|2026-12-01|NORMAL");
        assertEquals(normal.getId(), assignment(LAST_DAY_OF_MONTH, LAYER_NORMAL).getShiftTypeId());
        assertEquals(normal.getId(), assignment(FIRST_DAY_OF_NEXT_MONTH, LAYER_NORMAL).getShiftTypeId());

        save(FIRST_DAY_OF_NEXT_MONTH, LAYER_NORMAL, unavailable, "UPDATED");
        save(SECOND_DAY_OF_NEXT_MONTH, LAYER_NORMAL, vacation, "CREATED");
        save(SECOND_DAY_OF_NEXT_MONTH, LAYER_STANDBY, standby, "CREATED");
        save(LAST_DAY_OF_MONTH, LAYER_NORMAL, twentyFourHours, "REST_CONFLICT_AFTER_24H|2026-12-02|STANDBY");
        assertEquals(normal.getId(), assignment(LAST_DAY_OF_MONTH, LAYER_NORMAL).getShiftTypeId());
        assertEquals(standby.getId(), assignment(SECOND_DAY_OF_NEXT_MONTH, LAYER_STANDBY).getShiftTypeId());

        remove(SECOND_DAY_OF_NEXT_MONTH, LAYER_STANDBY);
        save(LAST_DAY_OF_MONTH, LAYER_NORMAL, twentyFourHours, "UPDATED");
        assertEquals(twentyFourHours.getId(), assignment(LAST_DAY_OF_MONTH, LAYER_NORMAL).getShiftTypeId());
        assertEquals(unavailable.getId(), assignment(FIRST_DAY_OF_NEXT_MONTH, LAYER_NORMAL).getShiftTypeId());
        assertEquals(vacation.getId(), assignment(SECOND_DAY_OF_NEXT_MONTH, LAYER_NORMAL).getShiftTypeId());
    }

    @Test
    void appliesToTwentyFourHourStandbyAcrossTheYearAndUnlocksAfterDeletion() throws Exception {
        ShiftType longStandby = shift("STANDBY-24H", 24, true);
        save("2026-12-31", LAYER_STANDBY, longStandby, "CREATED");

        save("2027-01-01", LAYER_STANDBY, standby, "REST_REQUIRED_AFTER_24H|2026-12-31|STANDBY");
        save("2027-01-02", LAYER_NORMAL, normal, "REST_REQUIRED_AFTER_24H|2026-12-31|STANDBY");
        save("2027-01-03", LAYER_NORMAL, normal, "CREATED");
        remove("2026-12-31", LAYER_STANDBY);

        save("2027-01-01", LAYER_NORMAL, normal, "CREATED");
        save("2027-01-02", LAYER_STANDBY, standby, "CREATED");
    }

    @Test
    void rejectsPromotingAUsedShiftTypeIfItsAssignmentsWouldCauseAConflict() throws Exception {
        save(LAST_DAY_OF_MONTH, LAYER_NORMAL, normal, "CREATED");
        save(SECOND_DAY_OF_NEXT_MONTH, LAYER_STANDBY, standby, "CREATED");

        mvc.perform(post("/shift-types/update")
                        .param("id", normal.getId().toString()).param("code", normal.getCode())
                        .param("hours", "24").param("year", "2026").param("month", "11"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMessage", containsString("2026-12-02")));

        assertEquals(8, assignment(LAST_DAY_OF_MONTH, LAYER_NORMAL).getHours());
        assertEquals(standby.getId(), assignment(SECOND_DAY_OF_NEXT_MONTH, LAYER_STANDBY).getShiftTypeId());
    }

    @Test
    void requiresShiftEligibilityAndAnAgreementForBothDatesOfATimedTwentyFourHourShift() throws Exception {
        normal.setPlanningDetails(new ShiftPlanningDetails(LocalTime.of(8, 0), LocalTime.of(8, 0),
                true, 24.0, null, true, true));
        shiftTypes.save(normal);
        save("2041-12-31", LAYER_NORMAL, normal, "EXTENDED_SHIFT_TYPE_NOT_ELIGIBLE");

        employee.configurePlanning(null, Set.of(normal.getId()), false);
        employee.registerAgreement(new WorkAgreement(UUID.randomUUID(), "EXPIRES-BEFORE-END",
                LocalDate.of(2041, 12, 31), LocalDate.of(2041, 12, 31), null, true, false));
        employees.save(employee);
        save("2041-12-31", LAYER_NORMAL, normal, "EXTENDED_SHIFT_AGREEMENT_REQUIRED");
        assertTrue(assignments.findByEmployee(employee).isEmpty());

        employee.registerAgreement(new WorkAgreement(UUID.randomUUID(), "COVERS-ENTIRE-SHIFT",
                LocalDate.of(2041, 12, 31), LocalDate.of(2042, 1, 1), null, true, false));
        employees.save(employee);
        save("2041-12-31", LAYER_NORMAL, normal, "CREATED");
    }

    @Test
    void blocksChangingAnAssignedShiftIntoAnUnauthorizedExtendedShift() throws Exception {
        save(LAST_DAY_OF_MONTH, LAYER_NORMAL, normal, "CREATED");
        mvc.perform(post("/shift-types/update")
                        .param("id", normal.getId().toString()).param("code", normal.getCode())
                        .param("hours", "24").param("year", "2026").param("month", "11"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMessage", containsString("nem lenne engedélyezett")));
        assertEquals(8, assignment(LAST_DAY_OF_MONTH, LAYER_NORMAL).getHours());
    }

    private void authorizeExtendedShift(ShiftType shift) {
        employee.configurePlanning(null, Set.of(shift.getId()), false);
        employee.registerAgreement(new WorkAgreement(UUID.randomUUID(), "SYNTHETIC-REST-TEST",
                LocalDate.of(2026, 1, 1), null, null, true, false));
        employees.save(employee);
    }

    @Test
    void leavesAnExistingSecondDayConflictInPlaceUntilExplicitDeletion() throws Exception {
        Assignment source = assignments.save(new Assignment(employee, LAST_DAY_OF_MONTH, LAYER_NORMAL, twentyFourHours));
        Assignment legacy = assignments.save(new Assignment(employee, SECOND_DAY_OF_NEXT_MONTH, LAYER_STANDBY, standby));

        mvc.perform(get("/assignments")).andExpect(status().isOk());
        save(SECOND_DAY_OF_NEXT_MONTH, LAYER_STANDBY, standby, "REST_REQUIRED_AFTER_24H|2026-11-30|NORMAL");
        assertEquals(legacy.getId(), assignment(SECOND_DAY_OF_NEXT_MONTH, LAYER_STANDBY).getId());

        remove(SECOND_DAY_OF_NEXT_MONTH, LAYER_STANDBY);
        assertEquals(source.getId(), assignment(LAST_DAY_OF_MONTH, LAYER_NORMAL).getId());
        assertEquals(1, assignments.findByEmployee(employee).size());
    }

    @Test
    void clearsAllLayersAndMarkersOnlyInTheRequestedMonth() throws Exception {
        Employee secondEmployee = employees.save(new Employee("Second month-clear employee", List.of(), 16));
        Assignment earlier = assignments.save(new Assignment(employee, "2040-01-31", LAYER_NORMAL, normal));
        Assignment later = assignments.save(new Assignment(secondEmployee, "2040-03-01", LAYER_NORMAL, normal));
        Assignment otherYear = assignments.save(new Assignment(employee, "2041-02-01", LAYER_NORMAL, normal));
        assignments.save(new Assignment(employee, "2040-02-01", LAYER_NORMAL, normal));
        assignments.save(new Assignment(employee, "2040-02-01", LAYER_STANDBY, standby));
        assignments.save(new Assignment(secondEmployee, "2040-02-28", LAYER_NORMAL, unavailable));
        assignments.save(new Assignment(secondEmployee, "2040-02-29", LAYER_NORMAL, vacation));

        mvc.perform(delete("/assignments/month").param("year", "2040").param("month", "13"))
                .andExpect(status().isBadRequest());
        mvc.perform(delete("/assignments/month").param("year", "2040").param("month", "2"))
                .andExpect(status().isOk())
                .andExpect(content().string("4"));

        assertEquals(List.of(earlier.getId(), otherYear.getId()), assignments.findByEmployee(employee).stream()
                .map(Assignment::getId).sorted().toList());
        assertEquals(List.of(later.getId()), assignments.findByEmployee(secondEmployee).stream()
                .map(Assignment::getId).toList());
        assertTrue(employees.existsById(secondEmployee.getId()));
        assertTrue(shiftTypes.existsById(vacation.getId()));
    }

    @Test
    void databaseRejectsDuplicateAssignmentsInEitherLayer() throws Exception {
        save(LAST_DAY_OF_MONTH, LAYER_NORMAL, normal, "CREATED");
        save(LAST_DAY_OF_MONTH, LAYER_STANDBY, standby, "CREATED");

        assertThrows(DataIntegrityViolationException.class, () -> assignments.saveAndFlush(
                new Assignment(employee, LAST_DAY_OF_MONTH, LAYER_NORMAL, alternate)));
        assertThrows(DataIntegrityViolationException.class, () -> assignments.saveAndFlush(
                new Assignment(employee, LAST_DAY_OF_MONTH, LAYER_STANDBY, standby)));
        assertEquals(2, assignments.findByEmployee(employee).size());
    }

    private ShiftType shift(String code, double hours, boolean isStandby) {
        return shiftTypes.save(new ShiftType("TEST-" + employee.getId() + "-" + code,
                hours, false, isStandby, false, ""));
    }

    private Assignment assignment(String date, String layer) {
        return assignments.findByEmployeeAndAssignmentDateAndAssignmentLayer(employee, date, layer).orElseThrow();
    }

    private void save(String date, String layer, ShiftType shift, String expected) throws Exception {
        mvc.perform(post("/assignments").contentType(MediaType.APPLICATION_JSON).content("""
                        {"employeeId": %d, "date": "%s", "assignmentLayer": "%s", "shiftTypeId": %d}
                        """.formatted(employee.getId(), date, layer, shift.getId())))
                .andExpect(status().isOk())
                .andExpect(content().string(expected));
    }

    private void remove(String date, String layer) throws Exception {
        mvc.perform(delete("/assignments").param("employeeId", employee.getId().toString())
                        .param("date", date).param("assignmentLayer", layer))
                .andExpect(status().isOk())
                .andExpect(content().string("OK"));
    }
}
