package com.pufi.scheduler.planning;

import com.pufi.scheduler.Assignment;
import com.pufi.scheduler.AssignmentRepository;
import com.pufi.scheduler.Employee;
import com.pufi.scheduler.EmployeeRepository;
import com.pufi.scheduler.ShiftType;
import com.pufi.scheduler.ShiftPlanningDetails;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.ServletException;
import java.sql.SQLException;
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
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    @Autowired
    private JdbcTemplate jdbc;

    private MockMvc mvc;
    private Employee firstEmployee;

    @BeforeEach
    void setUp() {
        mvc = webAppContextSetup(context).build();
        firstEmployee = employees.findAll().stream().min(Comparator.comparing(Employee::getId)).orElseThrow();
    }

    @Test
    void storesGroupSwitchesWithoutChangingTheStoredRuleValues() throws Exception {
        var team = teams.save(new PlanningTeam("Group switch fixture"));
        mvc.perform(groupSwitchForm(team)).andExpect(status().is3xxRedirection());

        var profiles = context.getBean(TeamRuleProfileRepository.class);
        var original = profiles.findAllByOrderByTeamNameAscNameAsc().stream()
                .filter(profile -> profile.getTeam().getId().equals(team.getId())).findFirst().orElseThrow();
        long id = original.getId();
        assertEquals(List.of(), storedDisabledGroups(id));

        mvc.perform(groupSwitchForm(team).param("id", Long.toString(id)).param("ruleGroupsSubmitted", "true")
                        .param("disabledGroups", "STAFFING", "WEEKLY_REST"))
                .andExpect(status().is3xxRedirection());
        assertEquals(List.of("STAFFING", "WEEKLY_REST"), storedDisabledGroups(id));
        assertEquals(original.getRules(), profiles.findById(id).orElseThrow().getRules());

        mvc.perform(groupSwitchForm(team).param("id", Long.toString(id)).param("ruleGroupsSubmitted", "true"))
                .andExpect(status().is3xxRedirection());
        assertEquals(List.of(), storedDisabledGroups(id));
        assertEquals(original.getRules(), profiles.findById(id).orElseThrow().getRules());
    }

    private MockHttpServletRequestBuilder groupSwitchForm(PlanningTeam team) {
        return post("/planning-profiles").param("teamId", team.getId().toString())
                .param("year", "2031").param("month", "4").param("name", "Group switches")
                .param("weekdayDay", "2").param("calendarRestMode", "OFF").param("sundayRestMode", "OFF");
    }

    @Test
    void roundTripsLegacyRestMinutesThroughHoursAndRejectsHoursAboveTheLimit() throws Exception {
        var team = teams.save(new PlanningTeam("Elapsed rest units fixture"));
        mvc.perform(groupSwitchForm(team).param("elapsedRestMinutes", "661"))
                .andExpect(status().is3xxRedirection());
        var profiles = context.getBean(TeamRuleProfileRepository.class);
        var profile = profiles.findAllByOrderByTeamNameAscNameAsc().stream()
                .filter(row -> row.getTeam().getId().equals(team.getId())).findFirst().orElseThrow();
        assertEquals("11.02", profile.getRules().elapsedRestHours());
        String id = profile.getId().toString();
        mvc.perform(groupSwitchForm(team).param("id", id).param("elapsedRestHours", "11,02").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
        assertEquals(661, profiles.findById(profile.getId()).orElseThrow().getRules().elapsedRestMinutes());

        mvc.perform(groupSwitchForm(team).param("id", id).param("elapsedRestHours", "24.001").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].fields[0].name").value("elapsedRestHours"))
                .andExpect(jsonPath("$.errors[0].fields[0].values[0]").value("24.001"));
        assertEquals(661, profiles.findById(profile.getId()).orElseThrow().getRules().elapsedRestMinutes());

        mvc.perform(groupSwitchForm(team).param("id", id).param("elapsedRestHours", "24").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
        var maximum = profiles.findById(profile.getId()).orElseThrow().getRules();
        assertEquals(1440, maximum.elapsedRestMinutes());
        assertEquals("24", maximum.elapsedRestHours());
    }

    private List<String> storedDisabledGroups(long profileId) {
        return jdbc.queryForList("""
                select rule_group from team_rule_profile_disabled_groups
                where profile_id = ? order by rule_group
                """, String.class, profileId);
    }

    @Test
    void teamSolverAppliesReenabledStaffingAndAlwaysEnforcesCalendarRest() throws Exception {
        var team = teams.save(new PlanningTeam("Solver switches fixture"));
        var normal = new ShiftType("SWITCH8", 8, false, false, false, "");
        normal.setPlanningDetails(new ShiftPlanningDetails(LocalTime.of(8, 0), LocalTime.of(16, 0),
                false, 8.0, null, true, false));
        normal = shiftTypes.save(normal);
        var extended = new ShiftType("SWITCH24", 24, false, false, false, "");
        extended.setPlanningDetails(new ShiftPlanningDetails(LocalTime.of(8, 0), LocalTime.of(8, 0),
                true, 24.0, null, true, true));
        extended = shiftTypes.save(extended);
        var person = new Employee("Solver switches employee", List.of(), 0);
        person.configurePlanning(team, Set.of(normal.getId(), extended.getId()), false);
        person = employees.save(person);
        assignments.save(new Assignment(person, "2040-05-31", Assignment.LAYER_NORMAL, extended));
        var conflict = assignments.save(new Assignment(person, "2040-06-02", Assignment.LAYER_NORMAL, normal));

        mvc.perform(solverSwitchForm(team).param("disabledGroups", "STAFFING", "CALENDAR_REST"))
                .andExpect(status().is3xxRedirection());
        var profile = context.getBean(TeamRuleProfileRepository.class).findAllByOrderByTeamNameAscNameAsc().stream()
                .filter(row -> row.getTeam().getId().equals(team.getId())).findFirst().orElseThrow();
        var preview = get("/schedule-planning/team-preview").param("year", "2040").param("month", "6")
                .param("teamId", team.getId().toString()).param("profileId", profile.getId().toString());
        mvc.perform(preview).andExpect(jsonPath("$.status").value("INFEASIBLE"));

        assignments.deleteById(conflict.getId());
        mvc.perform(preview).andExpect(jsonPath("$.status").value("OPTIMAL"))
                .andExpect(jsonPath("$.suggestions").isEmpty());

        mvc.perform(solverSwitchForm(team).param("id", profile.getId().toString())
                        .param("disabledGroups", "CALENDAR_REST"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(preview).andExpect(jsonPath("$.status").value("INFEASIBLE"));
    }

    private MockHttpServletRequestBuilder solverSwitchForm(PlanningTeam team) {
        return post("/planning-profiles").param("teamId", team.getId().toString())
                .param("year", "2040").param("month", "6").param("name", "Solver switches")
                .param("weekdayDay", "2").param("calendarRestMode", "OFF").param("sundayRestMode", "OFF")
                .param("ruleGroupsSubmitted", "true");
    }

    @Test
    void reportsAllActiveProfileErrorsWithoutPartiallyEditingTheSavedProfile() throws Exception {
        var team = teams.save(new PlanningTeam("Validation fixture"));
        mvc.perform(groupSwitchForm(team)).andExpect(status().is3xxRedirection());
        var profiles = context.getBean(TeamRuleProfileRepository.class);
        var original = profiles.findAllByOrderByTeamNameAscNameAsc().stream()
                .filter(row -> row.getTeam().getId().equals(team.getId())).findFirst().orElseThrow();
        long id = original.getId();

        mvc.perform(groupSwitchForm(team).param("id", Long.toString(id)).accept(MediaType.APPLICATION_JSON)
                        .param("averageWeeklyWorkHours", "48").param("elevatedAverageWeeklyWorkHours", "44")
                        .param("weeklyReferenceStart", "2040-01").param("weeklyReferenceMonths", "2")
                        .param("weekdayStandbyDay", "1")
                        .param("officeTargetPercent", "50").param("officeTolerancePoints", "60")
                        .param("workdayHours", "not-an-hour"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(4))
                .andExpect(jsonPath("$.errors[0].fields[0].name").value("workdayHours"))
                .andExpect(jsonPath("$.errors[0].fields[0].values[0]").value("not-an-hour"))
                .andExpect(jsonPath("$.errors[2].fields[0].name").value("averageWeeklyWorkHours"))
                .andExpect(jsonPath("$.errors[2].fields[1].values[0]").value("44"));
        assertEquals(original.getRules(), profiles.findById(id).orElseThrow().getRules());
        assertEquals(List.of(), storedDisabledGroups(id));
    }

    @Test
    void savesOutOfRangeInactiveSettingsAndPreservesEarlierValuesOnUnparseableInput() throws Exception {
        var team = teams.save(new PlanningTeam("Inactive validation fixture"));
        mvc.perform(groupSwitchForm(team).accept(MediaType.APPLICATION_JSON).param("ruleGroupsSubmitted", "true")
                        .param("disabledGroups", "OFFICE_SHARE", "WEEKDAY_STANDBY")
                        .param("officeTargetPercent", "120").param("officeTolerancePoints", "140")
                        .param("weekdayStandbyDay", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.redirect").isString());
        var profiles = context.getBean(TeamRuleProfileRepository.class);
        var original = profiles.findAllByOrderByTeamNameAscNameAsc().stream()
                .filter(row -> row.getTeam().getId().equals(team.getId())).findFirst().orElseThrow();
        assertEquals(120, original.getRules().officeTargetPercent());
        assertEquals(2, original.getRules().weekdayStandbyDay());
        assertEquals(List.of("OFFICE_SHARE", "WEEKDAY_STANDBY"), storedDisabledGroups(original.getId()));

        mvc.perform(groupSwitchForm(team).param("id", original.getId().toString()).accept(MediaType.APPLICATION_JSON)
                        .param("officeTargetPercent", "malformed"))
                .andExpect(status().isOk());
        var updated = profiles.findById(original.getId()).orElseThrow();
        assertEquals(120, updated.getRules().officeTargetPercent());
        assertEquals(2, updated.getRules().weekdayStandbyDay());

        mvc.perform(groupSwitchForm(team).param("id", original.getId().toString()).accept(MediaType.APPLICATION_JSON)
                        .param("ruleGroupsSubmitted", "true").param("disabledGroups", "WEEKDAY_STANDBY")
                        .param("officeTargetPercent", "120"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].fields[0].name").value("officeTargetPercent"));
        assertEquals(List.of("OFFICE_SHARE", "WEEKDAY_STANDBY"), storedDisabledGroups(original.getId()));
    }

    @Test
    void rejectsAProvableCrossGroupRestConflictOnlyWhenBothGroupsAreActive() throws Exception {
        var team = teams.save(new PlanningTeam("Rest conflict fixture"));
        var form = groupSwitchForm(team).accept(MediaType.APPLICATION_JSON)
                .param("restAccounting", "DAYS").param("minimumRestDaysPerWeek", "7")
                .param("weekdayOffice", "1").param("weekendOffice", "1").param("holidayOffice", "1")
                .param("ruleGroupsSubmitted", "true");
        mvc.perform(form).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].fields[0].group").value("Heti pihenő"))
                .andExpect(jsonPath("$.errors[0].fields[1].group").value("Irodai minimumlétszám"));
        mvc.perform(form.param("disabledGroups", "OFFICE_STAFFING")).andExpect(status().isOk());
    }

    @Test
    void rollsBackTheProfileWhenWritingDisabledGroupsFails() throws Exception {
        var team = teams.save(new PlanningTeam("Transaction failure fixture"));
        mvc.perform(groupSwitchForm(team)).andExpect(status().is3xxRedirection());
        var profiles = context.getBean(TeamRuleProfileRepository.class);
        var original = profiles.findAllByOrderByTeamNameAscNameAsc().stream()
                .filter(row -> row.getTeam().getId().equals(team.getId())).findFirst().orElseThrow();
        long id = original.getId();

        jdbc.execute("""
                alter table team_rule_profile_disabled_groups
                add constraint test_profile_save_failure check (profile_id <> %d or rule_group <> 'OFFICE_STAFFING')
                """.formatted(id));
        try {
            var failure = assertThrows(ServletException.class, () -> mvc.perform(post("/planning-profiles")
                    .param("id", Long.toString(id)).param("teamId", team.getId().toString())
                    .param("year", "2031").param("month", "4").param("name", "Profile update to roll back")
                    .param("weekdayDay", "5").param("calendarRestMode", "OFF").param("sundayRestMode", "OFF")
                    .param("ruleGroupsSubmitted", "true").param("disabledGroups", "OFFICE_STAFFING")));
            var sqlFailure = assertInstanceOf(SQLException.class, NestedExceptionUtils.getMostSpecificCause(failure));
            assertEquals("23513", sqlFailure.getSQLState());
        } finally {
            jdbc.execute("alter table team_rule_profile_disabled_groups drop constraint test_profile_save_failure");
        }

        var saved = profiles.findById(id).orElseThrow();
        assertEquals(original.getName(), saved.getName());
        assertEquals(original.getRules(), saved.getRules());
        assertEquals(original.getVersion(), saved.getVersion());
        assertEquals(List.of(), storedDisabledGroups(id));
    }

    @Test
    void disablingAGroupInvalidatesAnExistingTeamPreview() throws Exception {
        var team = teams.save(new PlanningTeam("Stale group preview fixture"));
        var shift = new ShiftType("STALE8", 8, false, false, false, "");
        shift.setPlanningDetails(new ShiftPlanningDetails(LocalTime.of(8, 0), LocalTime.of(16, 0),
                false, 8.0, null, true, false));
        shift = shiftTypes.save(shift);
        var employee = new Employee("Stale group preview employee", List.of(), 0);
        employee.configurePlanning(team, Set.of(shift.getId()), false);
        employees.save(employee);

        var form = post("/planning-profiles").param("teamId", team.getId().toString())
                .param("year", "2041").param("month", "1").param("name", "Preview profile")
                .param("holidayDay", "1").param("holidayOverridesWeekend", "true")
                .param("calendarRestMode", "OFF").param("sundayRestMode", "OFF");
        mvc.perform(form).andExpect(status().is3xxRedirection());
        var profile = context.getBean(TeamRuleProfileRepository.class).findAllByOrderByTeamNameAscNameAsc().stream()
                .filter(row -> row.getTeam().getId().equals(team.getId())).findFirst().orElseThrow();
        var response = mvc.perform(get("/schedule-planning/team-preview").param("year", "2041").param("month", "1")
                        .param("teamId", team.getId().toString()).param("profileId", profile.getId().toString()))
                .andExpect(jsonPath("$.suggestions[0].date").value("2041-01-01")).andReturn();
        String token = JsonPath.read(response.getResponse().getContentAsString(), "$.token");
        mvc.perform(form.param("id", profile.getId().toString()).param("ruleGroupsSubmitted", "true")
                        .param("disabledGroups", "STAFFING"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/schedule-planning/team-apply").session((MockHttpSession) response.getRequest().getSession(false))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isConflict());
        assertEquals(0, forMonth(YearMonth.of(2041, 1)).size());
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

    @Test
    void elevatedWeeklyLimitNeedsAnAgreementCoveringTheWholeReferencePeriod() throws Exception {
        var month = YearMonth.of(2038, 2);
        var team = teams.save(new PlanningTeam("Whole period cap team"));
        var shift = new ShiftType("WEEKBASE", 8, false, false, false, "");
        shift.setPlanningDetails(new ShiftPlanningDetails(LocalTime.of(8, 0), LocalTime.of(16, 0),
                false, 8.0, null, true, false));
        shift = shiftTypes.save(shift);
        var employee = new Employee("Whole period cap employee", List.of(), 0);
        employee.configurePlanning(team, Set.of(shift.getId()), false);
        employees.save(employee);
        assignments.save(new Assignment(employee, "2038-01-03", Assignment.LAYER_NORMAL, shift));
        assignments.save(new Assignment(employee, "2038-02-01", Assignment.LAYER_NORMAL, shift));
        mvc.perform(post("/planning-profiles").param("teamId", team.getId().toString()).param("name", "Weekly limits")
                        .param("year", "2038").param("month", "2").param("calendarRestMode", "OFF")
                        .param("sundayRestMode", "OFF").param("weeklyReferenceStart", "2038-01")
                        .param("weeklyReferenceMonths", "2").param("averageWeeklyWorkHours", "1")
                        .param("elevatedAverageWeeklyWorkHours", "2"))
                .andExpect(status().is3xxRedirection());
        var profile = context.getBean(TeamRuleProfileRepository.class).findAllByOrderByTeamNameAscNameAsc().stream()
                .filter(row -> row.getTeam().getId().equals(team.getId())).findFirst().orElseThrow();
        var preview = get("/schedule-planning/team-preview").param("year", "2038").param("month", "2")
                .param("teamId", team.getId().toString()).param("profileId", profile.getId().toString());
        mvc.perform(preview).andExpect(jsonPath("$.status").value("INFEASIBLE"));

        employee.registerAgreement(new WorkAgreement(UUID.randomUUID(), "ONLY-LAST-MONTH",
                month.atDay(1), month.atEndOfMonth(), null, false, true));
        employee.registerAgreement(new WorkAgreement(UUID.randomUUID(), "ONLY-LONG-SHIFT",
                month.minusMonths(1).atDay(1), month.atEndOfMonth(), null, true, false));
        employees.save(employee);
        mvc.perform(preview).andExpect(jsonPath("$.status").value("INFEASIBLE"));

        UUID id = UUID.randomUUID();
        employee.registerAgreement(new WorkAgreement(id, "ENTIRE-PERIOD",
                month.minusMonths(1).atDay(1), month.atEndOfMonth(), null, false, true));
        employees.save(employee);
        mvc.perform(preview).andExpect(jsonPath("$.status").value("OPTIMAL"))
                .andExpect(jsonPath("$.unchanged").value(1));
        mvc.perform(post("/employees/agreements/revoke").param("employeeId", employee.getId().toString())
                        .param("agreementId", id.toString()).param("revokedFrom", "2038-02-28")
                        .param("year", "2038").param("month", "2"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(preview).andExpect(jsonPath("$.status").value("INFEASIBLE"));
        assertEquals(1, forMonth(month).size());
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
