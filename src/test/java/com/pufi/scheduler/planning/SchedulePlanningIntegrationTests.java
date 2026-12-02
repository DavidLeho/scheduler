package com.pufi.scheduler.planning;

import com.pufi.scheduler.Assignment;
import com.pufi.scheduler.AssignmentRepository;
import com.pufi.scheduler.Employee;
import com.pufi.scheduler.EmployeeRepository;
import com.pufi.scheduler.ShiftType;
import com.pufi.scheduler.ShiftPlanningDetails;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;
import org.springframework.mock.web.MockHttpSession;
import com.pufi.scheduler.ShiftTypeRepository;
import java.time.YearMonth;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:scheduler-test",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class SchedulePlanningIntegrationTests {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private EmployeeRepository employees;
    @Autowired
    private ShiftTypeRepository shiftTypes;
    @Autowired
    private AssignmentRepository assignments;

    @Autowired
    private PlanningTeamRepository teams;

    private MockMvc mvc;
    private Employee firstEmployee;

    @BeforeEach
    void setUp() {
        mvc = webAppContextSetup(context).build();
        firstEmployee = employees.findAll().stream().min(Comparator.comparing(Employee::getId)).orElseThrow();
    }

    @Test
    void keepsPreviewReadOnlyAndAddsOnlyMissingWorkWhenAccepted() throws Exception {
        YearMonth month = YearMonth.of(2031, 4);
        Assignment manual = add(firstEmployee, month.atDay(1), "A");
        Assignment vacation = add(firstEmployee, month.atDay(2), "SZ");
        Assignment unavailable = add(firstEmployee, month.atDay(3), "-");

        String preview = mvc.perform(get("/schedule-planning/preview").param("year", "2031").param("month", "4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skippedDays").value(1))
                .andExpect(jsonPath("$.suggestions[0].date").value("2031-04-02"))
                .andExpect(jsonPath("$.suggestions[0].employeeId").value(not(firstEmployee.getId().intValue())))
                .andReturn().getResponse().getContentAsString();

        mvc.perform(get("/schedule-planning/preview").param("year", "2031").param("month", "4"))
                .andExpect(content().json(preview));
        assertEquals(3, forMonth(month).size());

        mvc.perform(post("/schedule-planning/apply").contentType(MediaType.APPLICATION_JSON).content(preview))
                .andExpect(status().isNoContent());

        assertEquals(32, forMonth(month).size());
        assertEquals("A", assignments.findById(manual.getId()).orElseThrow().getShiftCode());
        assertEquals("SZ", assignments.findById(vacation.getId()).orElseThrow().getShiftCode());
        assertEquals("-", assignments.findById(unavailable.getId()).orElseThrow().getShiftCode());

        mvc.perform(post("/schedule-planning/apply").contentType(MediaType.APPLICATION_JSON).content(preview))
                .andExpect(status().isConflict());
        assertEquals(32, forMonth(month).size());
    }

    @Test
    void rejectsAStalePreviewWithoutSavingAnyOfItsSuggestions() throws Exception {
        YearMonth month = YearMonth.of(2031, 5);
        String preview = mvc.perform(get("/schedule-planning/preview").param("year", "2031").param("month", "5"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Assignment manual = add(firstEmployee, month.atEndOfMonth(), "B");

        mvc.perform(post("/schedule-planning/apply").contentType(MediaType.APPLICATION_JSON).content(preview))
                .andExpect(status().isConflict());

        assertEquals(List.of(manual.getId()), forMonth(month).stream().map(Assignment::getId).toList());
    }

    @Test
    void previewHonorsRestFromOutsideTheDisplayedMonth() throws Exception {
        YearMonth month = YearMonth.of(2032, 8);
        ShiftType standby = shiftTypes.save(new ShiftType("PLAN24S", 24, false, true, false, ""));
        assignments.save(new Assignment(firstEmployee, "2032-07-31", Assignment.LAYER_STANDBY, standby));

        mvc.perform(get("/schedule-planning/preview").param("year", "2032").param("month", "8"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestions[0].date").value("2032-08-01"))
                .andExpect(jsonPath("$.suggestions[0].employeeId").value(not(firstEmployee.getId().intValue())))
                .andExpect(jsonPath("$.suggestions[1].employeeId").value(not(firstEmployee.getId().intValue())))
                .andExpect(jsonPath("$.suggestions[2].employeeId").value(firstEmployee.getId().intValue()));

        assertEquals(0, forMonth(month).size());
    }

    @Test
    void teamPreviewRequiresExtendedPermissionAndRejectsAcceptanceAfterWithdrawal() throws Exception {
        var month = YearMonth.of(2037, 1);
        var team = teams.save(new PlanningTeam("Extended shift preview team"));
        var shift = new ShiftType("PLAN24N", 24, false, false, false, "");
        shift.setPlanningDetails(new ShiftPlanningDetails(LocalTime.of(8, 0), LocalTime.of(8, 0),
                true, 24.0, null, true, true));
        shift = shiftTypes.save(shift);
        var employee = new Employee("Extended shift preview employee", List.of(), 0);
        employee.configurePlanning(team, Set.of(shift.getId()), false);
        employees.save(employee);
        mvc.perform(post("/planning-profiles").param("teamId", team.getId().toString()).param("name", "Extended preview")
                        .param("year", "2037").param("month", "1").param("calendarRestMode", "OFF")
                        .param("sundayRestMode", "OFF").param("holidayDay", "1").param("holidayOverridesWeekend", "true"))
                .andExpect(status().is3xxRedirection());
        var profile = context.getBean(TeamRuleProfileRepository.class).findAllByOrderByTeamNameAscNameAsc().stream()
                .filter(row -> row.getTeam().getId().equals(team.getId())).findFirst().orElseThrow();
        var preview = get("/schedule-planning/team-preview").param("year", "2037").param("month", "1")
                .param("teamId", team.getId().toString()).param("profileId", profile.getId().toString());
        mvc.perform(preview).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INFEASIBLE"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("megállapodás")));

        UUID id = UUID.randomUUID();
        employee.registerAgreement(new WorkAgreement(id, "APPROVAL-SYNTHETIC", month.atDay(1), month.atDay(2),
                null, true, false));
        employees.save(employee);
        var response = mvc.perform(preview).andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestions[0].date").value("2037-01-01")).andReturn();
        String token = JsonPath.read(response.getResponse().getContentAsString(), "$.token");
        mvc.perform(post("/employees/agreements/revoke").param("employeeId", employee.getId().toString())
                        .param("agreementId", id.toString()).param("revokedFrom", "2037-01-02")
                        .param("year", "2037").param("month", "1"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/schedule-planning/team-apply").session((MockHttpSession) response.getRequest().getSession(false))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isConflict());
        assertEquals(0, forMonth(month).size());
    }

    private Assignment add(Employee employee, LocalDate date, String code) {
        ShiftType shift = shiftTypes.findByCodeIgnoreCase(code).orElseThrow();
        return assignments.save(new Assignment(employee, date.toString(), Assignment.LAYER_NORMAL, shift));
    }

    private List<Assignment> forMonth(YearMonth month) {
        return assignments.findByAssignmentDateIn(month.atDay(1).datesUntil(month.atEndOfMonth().plusDays(1))
                .map(LocalDate::toString).toList());
    }
}
