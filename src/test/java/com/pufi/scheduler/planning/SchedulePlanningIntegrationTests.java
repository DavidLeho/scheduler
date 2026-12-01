package com.pufi.scheduler.planning;

import com.pufi.scheduler.Assignment;
import com.pufi.scheduler.AssignmentRepository;
import com.pufi.scheduler.Employee;
import com.pufi.scheduler.EmployeeRepository;
import com.pufi.scheduler.ShiftType;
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

    private Assignment add(Employee employee, LocalDate date, String code) {
        ShiftType shift = shiftTypes.findByCodeIgnoreCase(code).orElseThrow();
        return assignments.save(new Assignment(employee, date.toString(), Assignment.LAYER_NORMAL, shift));
    }

    private List<Assignment> forMonth(YearMonth month) {
        return assignments.findByAssignmentDateIn(month.atDay(1).datesUntil(month.atEndOfMonth().plusDays(1))
                .map(LocalDate::toString).toList());
    }
}
