# Implemented business rules

These rules describe current application behavior. Dates, employees and shift examples are synthetic. Test references describe dedicated assertions, with the full coverage inventory in [TESTING.md](TESTING.md). See [ARCHITECTURE.md](ARCHITECTURE.md#http-endpoints) for HTTP contracts.

## Rule catalog

### BR-001 — Initial data

At controller construction, empty skill, shift-type and employee repositories are seeded independently. Empty catalogs get skills A–E, shift types A (12 h day), B (8 h night), C (12 h standby/home office) and four sample employees when the employee repository is empty. System shift types are ensured separately.

**Example.** An empty database loads sample employees and can immediately display a grid.

**Source.** [Controller constructor](src/main/java/com/pufi/scheduler/CalendarController.java#L34)

**Automated coverage.** Context load exercises startup. Assignment tests also depend on the seeded `-` record. Seed counts and values have no dedicated assertions.

### BR-002 — Employee identity and vacation input

Create/update trims the name, rejects blank or case-insensitive duplicate names and requires a nonnegative integer vacation allocation. The update excludes the current ID from duplicate checks and rejects an unknown ID.

**Example.** ` Taylor ` becomes `Taylor`. A second employee named `taylor` or an allocation of −1 is rejected.

**Source.** [addEmployee](src/main/java/com/pufi/scheduler/CalendarController.java#L267) and [updateEmployee](src/main/java/com/pufi/scheduler/CalendarController.java#L304)

**Automated coverage.** [Management E2E](e2e/tests/management.spec.ts) covers successful creation with a vacation allocation. Invalid forms and duplicate names remain uncovered.

### BR-003 — Employee skill selections

Employee create/update stores the supplied list of skill names as strings. An omitted selection becomes an empty list. The form reads choices from the skill catalog, while the write handler performs no membership or duplicate check on the submitted list. Skills do not restrict shift eligibility.

**Example.** An employee update submitted with no checkboxes clears previous selections.

**Source.** [updateEmployee](src/main/java/com/pufi/scheduler/CalendarController.java#L304) and [Employee.java](src/main/java/com/pufi/scheduler/Employee.java)

**Automated coverage.** No dedicated automated assertion in the current suite.

### BR-004 — Employee deletion

Deleting an existing employee first deletes all that employee's assignments across dates and layers, then deletes the employee. Missing IDs produce a flash error. The operation spans separate repository writes.

**Example.** Deleting one employee removes both their normal and standby assignments on the same day.

**Source.** [deleteEmployee](src/main/java/com/pufi/scheduler/CalendarController.java#L353)

**Automated coverage.** No dedicated automated assertion in the current suite.

### BR-005 — Skill catalog

Skill creation trims name and optional description. Blank and exact duplicate names are rejected. Lookup uses the entered case. Editing changes only the trimmed description of an existing ID.

**Example.** ` Dispatch ` is saved as `Dispatch`. Creating another `Dispatch` is rejected. `dispatch` is a distinct value in the default database.

**Source.** [addSkill](src/main/java/com/pufi/scheduler/CalendarController.java#L539) and [updateSkillDescription](src/main/java/com/pufi/scheduler/CalendarController.java#L572)

**Automated coverage.** No dedicated automated assertion in the current suite.

### BR-006 — Skill deletion

Deletion looks up an exact name, removes the catalog entry and iterates all employees, removing one occurrence of that skill name from each employee's list. Missing names produce a flash error. There is no skill-catalog foreign key behind the string list.

**Example.** Deleting `Dispatch` removes the usual single selection per employee. If a direct request previously stored the name twice, one duplicate can remain.

**Source.** [deleteSkill](src/main/java/com/pufi/scheduler/CalendarController.java#L595) and [Employee.removeSkill](src/main/java/com/pufi/scheduler/Employee.java)

**Automated coverage.** No dedicated automated assertion in the current suite.

### BR-007 — Shift type fields and validation

The controller trims and uppercases codes, rejects blank or case-insensitive duplicates, rejects hours below zero and trims descriptions. An absent description becomes empty. Night, standby and home-office flags are set by checkbox parameter presence. An update rejects an unknown ID. The management form limits codes to 10 characters and offers half-hour increments. The controller does not enforce those two browser limits, an upper bound or a finite-number check.

**Example.** ` n8 ` with 8 hours and the night checkbox becomes `N8`. Zero hours pass the nonnegative check.

**Source.** [addShiftType](src/main/java/com/pufi/scheduler/CalendarController.java#L379), [updateShiftType](src/main/java/com/pufi/scheduler/CalendarController.java#L430) and [shift form](src/main/resources/templates/manage.html#L48)

**Automated coverage.** No dedicated automated assertion in the current suite.

The management forms also store optional planning details independently of the original calendar hours. A timed configuration requires both start and end and must span more than zero and at most 24 local clock hours. Work and standby accounting fields accept nonnegative finite values. Staffing fields distinguish yes, no and unspecified. Existing shift types retain unspecified planning values until edited. The calendar calculations and current generator continue using their existing inputs.

**Planning example.** A standby type can retain 24 calendar hours and store 0 credited work hours and 24 standby hours. The [mapping draft](SHIFT_TYPE_MAPPING.md) lists the proposed first team's values.

### BR-008 — System shift types

Startup creates or restores the metadata of `SZ` (8 h vacation) and `-` (0 h unavailable). Both are normal shifts with night, standby and home-office flags cleared. The management list excludes them, and update/delete handlers reject them.

**Example.** An attempt to delete `SZ` from management is rejected.

**Source.** [ensureSpecialShiftTypesExist](src/main/java/com/pufi/scheduler/CalendarController.java#L622), [updateShiftType](src/main/java/com/pufi/scheduler/CalendarController.java#L430) and [deleteShiftType](src/main/java/com/pufi/scheduler/CalendarController.java#L495)

**Automated coverage.** Assignment tests exercise the `-` marker. Catalog protection and `SZ` metadata have no dedicated assertions.

### BR-009 — Referenced shift types

Deletion is rejected if any assignment references the type. Updates to non-system types are allowed even when referenced, subject to the rest check when changing a type to 24 hours (BR-015). Assignment reads use the linked type's current metadata. Other edits can still alter historical totals or leave assignments inconsistent with the current flags.

**Example.** Changing an assigned type from 8 h to 24 h fails if a linked assignment would conflict with work on either of the following two days.

**Source.** [updateShiftType](src/main/java/com/pufi/scheduler/CalendarController.java#L430), [deleteShiftType](src/main/java/com/pufi/scheduler/CalendarController.java#L495) and [Assignment.java](src/main/java/com/pufi/scheduler/Assignment.java)

**Automated coverage.** No dedicated automated assertion in the current suite.

### BR-010 — Normal and standby layers

`STANDBY` is matched case-insensitively. All other inputs, including omitted values, normalize to `NORMAL`. A shift's standby flag must agree with the requested layer. The browser hides mismatched picker choices.

**Example.** A standby shift submitted to the normal layer returns `STANDBY_ONLY_ALLOWED_IN_STANDBY_ROW`.

**Source.** [createOrUpdateAssignment](src/main/java/com/pufi/scheduler/CalendarController.java#L142) and [layer-specific picker styles](src/main/resources/static/calendar.css#L673)

**Automated coverage.** [rejectsShiftTypesInTheWrongLayer](src/test/java/com/pufi/scheduler/AssignmentIntegrationTests.java#L84) covers both mismatch directions. [Assignment E2E](e2e/tests/assignments.spec.ts) covers normal and standby in separate rows. Fallback inputs are untested.

### BR-011 — Assignment uniqueness

An assignment has a generated ID and a scheduling key of employee, date and layer. The database rejects duplicate keys while allowing one normal and one standby entry on the same day.

**Example.** A normal and a standby record for one employee on 2026-11-30 can coexist. A second direct insert into either layer violates the constraint.

**Source.** [assignment-constraints.sql](src/main/resources/assignment-constraints.sql) and [AssignmentRepository.java](src/main/java/com/pufi/scheduler/AssignmentRepository.java)

**Automated coverage.** [databaseRejectsDuplicateAssignmentsInEitherLayer](src/test/java/com/pufi/scheduler/AssignmentIntegrationTests.java#L120)

### BR-012 — Assignment create and update

The save handler validates employee, shift, layer and the rest rule. It inserts a missing key and returns `CREATED`, or updates the linked type of the existing row in place and returns `UPDATED`. Unknown employee or shift IDs return their respective `*_NOT_FOUND` tokens.

**Example.** Replacing an 8 h normal entry with a 12 h type retains the normal assignment ID and the same-day standby entry.

**Source.** [createOrUpdateAssignment](src/main/java/com/pufi/scheduler/CalendarController.java#L142)

**Automated coverage.** [updatesNormalAssignmentInPlaceAndKeepsStandbySeparate](src/test/java/com/pufi/scheduler/AssignmentIntegrationTests.java#L63) covers creation and replacement. [Assignment E2E](e2e/tests/assignments.spec.ts) covers both operations and persistence across reload. Missing IDs are untested.

### BR-013 — Assignment deletion

DELETE looks up employee, exact date text and normalized layer. It deletes the matching row and returns `OK`, returns `NOT_FOUND` if the row is absent or returns `EMPLOYEE_NOT_FOUND` for an unknown employee. The browser clears the display on `OK` or `NOT_FOUND`.

**Example.** Clearing standby leaves the same-day normal shift intact.

**Source.** [deleteAssignment](src/main/java/com/pufi/scheduler/CalendarController.java#L209) and [deleteAssignmentFromCell](src/main/resources/static/calendar.js#L101)

**Automated coverage.** [updatesNormalAssignmentInPlaceAndKeepsStandbySeparate](src/test/java/com/pufi/scheduler/AssignmentIntegrationTests.java#L63) covers a successful standby deletion. [Assignment E2E](e2e/tests/assignments.spec.ts) covers clearing normal and standby cells. Missing-record cases are untested.

### BR-014 — Two rest days after a 24-hour shift

A shift of exactly 24 hours in either layer requires the next two calendar days to be rest days. The server rejects normal work and standby on those days. An empty row, a normal `-` marker or a normal `SZ` vacation marker is compatible with rest. Markers are assigned manually. The rule does not create any assignment.

The calendar disables the pickers in both rows and shows a distinct background and a tooltip with the triggering date. It recalculates the locks after a successful save or deletion. If an older assignment conflicts, the cell keeps its value and offers an explicit removal action in its own month. One remaining qualifying shift is enough to keep a day locked.

**Example.** A 24 h standby shift on 2026-12-31 locks both rows on 2027-01-01 and 2027-01-02. January 3 is outside that lock.

**Source.** [findRestConflict](src/main/java/com/pufi/scheduler/CalendarController.java#L762) and [updateRestLocks](src/main/resources/static/calendar.js#L150)

**Automated coverage.** [Java integration tests](src/test/java/com/pufi/scheduler/AssignmentIntegrationTests.java) and [assignment E2E](e2e/tests/assignments.spec.ts) cover both layers, shortening and deleting a 24-hour shift, both calendar boundaries and the rest markers. E2E also checks disabled buttons, tooltip text and both themes.

### BR-015 — Rest rule when saving the earlier day

Before creating or replacing an assignment with a 24-hour type, the next two calendar days must contain no normal work and no standby. Existing normal `-` and `SZ` markers are preserved and do not block the save. If there is a conflict, the save is rejected and the calendar reports the conflicting date and layer. Changing a used shift type to 24 hours validates its affected assignments before updating the catalog.

**Example.** A December 31 24-hour shift can be saved if January 1 has `-` and January 2 has `SZ`. A standby assignment on January 2 prevents the save and stays in place.

**Source.** [findRestConflict](src/main/java/com/pufi/scheduler/CalendarController.java#L762) and [findRestViolationForShiftTypeUpdate](src/main/java/com/pufi/scheduler/CalendarController.java#L790)

**Automated coverage.** [Java integration tests](src/test/java/com/pufi/scheduler/AssignmentIntegrationTests.java) check rejection without mutation, catalog changes and explicit cleanup of legacy conflicts. [Assignment E2E](e2e/tests/assignments.spec.ts) checks a second-day conflict across months and an allowed save after clearing it.

### BR-016 — Assignment serialization

Assignment POST and DELETE use an employee row lock in a transaction. POST also locks the selected shift type before the employee. A catalog change that increases a used type to 24 hours locks the affected employee rows in ID order under the shift-type lock. This keeps the check and update against the same scheduling state.

**Example.** Two requests that schedule the earlier 24-hour shift and the next day's standby change for the same employee are checked serially through these endpoints.

**Source.** [createOrUpdateAssignment](src/main/java/com/pufi/scheduler/CalendarController.java#L142), [deleteAssignment](src/main/java/com/pufi/scheduler/CalendarController.java#L209) and [EmployeeRepository.java](src/main/java/com/pufi/scheduler/EmployeeRepository.java)

**Automated coverage.** Integration tests exercise ordinary transactional writes. There is no parallel-write test or forced rollback test.

### BR-017 — Month selection and calendar cells

Calendar and management default to the server's current month if either query value is absent. The calendar shows the selected month and two preceding days, labels days in Hungarian and marks weekends, today and holidays independently. The browser allows opening shift pickers only on current-month cells. The HTTP assignment API has no selected-month restriction.

**Example.** January displays December 30 and 31 as context. February includes 29 only when the selected year is a leap year.

**Source.** [calendar](src/main/java/com/pufi/scheduler/CalendarController.java#L72), [createScheduleDays](src/main/java/com/pufi/scheduler/CalendarController.java#L658), [ScheduleDay.java](src/main/java/com/pufi/scheduler/ScheduleDay.java) and [cell picker handler](src/main/resources/static/calendar.js#L9)

**Automated coverage.** [Calendar E2E](e2e/tests/calendar.spec.ts) verifies the monthly calendar and navigation across a year boundary. The two context days and leap-year layout have no dedicated assertions.

### BR-018 — Monthly vacation balance

The browser subtracts the selected month's `SZ` hours from the employee's stored vacation allocation. It does not write back the balance or reject assignments that drive the displayed value below zero. Negative balances and balances from 0 through 16 h get separate styles.

**Example.** With a 24 h allocation and two 8 h `SZ` entries, the selected month shows 8 h remaining. The next month calculates from the 24 h base again.

**Source.** [updateEmployeeSummary](src/main/resources/static/calendar.js#L266)

**Automated coverage.** No dedicated automated assertion in the current suite.

### BR-019 — Monthly hours and home-office percentage

Only current-month cells contribute. Ordinary normal work contributes count and total hours, plus night or home-office hours if flagged. Standby contributes only to standby hours. `SZ` adds to total and vacation use without increasing the shift count. `-` contributes nothing. Home-office percentage is rounded to a whole number, defaults to 0 when total is zero and changes color above 40% and above 50%.

**Example.** An 8 h home-office normal shift, 8 h `SZ` and 6 h standby yield 16 h total, one shift, 6 h standby and 50% home office.

**Source.** [updateEmployeeSummary](src/main/resources/static/calendar.js#L266) and [calculateHomeOfficePercent](src/main/resources/static/calendar.js#L367)

**Automated coverage.** No dedicated automated assertion in the current suite.

### BR-020 — Holidays and special-day overrides

Calendar loading inserts absent default holiday records for all years represented by its date range. Defaults are January 1, March 15, May 1, August 20, October 23, November 1 and December 25–26, plus Good Friday, Easter Monday and Pentecost Monday. Toggling a holiday sets it to `NORMAL` with an empty name. Turning it on uses the default name if known or `Egyedi piros betűs nap`. Existing overrides survive default initialization. Holidays and weekends affect display and do not block assignment creation. `WORKING_DAY` exists in the model without a management flow or distinct calendar rendering.

**Example.** Turning off a default holiday keeps it off after reopening the month, since the date row still exists.

**Source.** [toggleHoliday](src/main/java/com/pufi/scheduler/CalendarController.java#L241), [ensureFixedSpecialDaysExist](src/main/java/com/pufi/scheduler/CalendarController.java#L696) and [HolidayDefaults.java](src/main/java/com/pufi/scheduler/HolidayDefaults.java)

**Automated coverage.** No dedicated automated assertion in the current suite.

### BR-021 — Excel export

The download includes all employees, assignments, skills and shift types in `Dolgozók`, `Beosztások`, `Skillek` and `Műszakok`. Assignments include date text, employee and shift references, shift code, hours, flags and description. Flags use `igen`/`nem`. The assignment layer is not a separate column. Employee vacation represents the stored allocation. Special days and monthly summaries are outside the workbook.

**Example.** Downloading from November also includes December assignments and the current shift-type metadata linked to them.

**Source.** [ExcelExportController.java](src/main/java/com/pufi/scheduler/ExcelExportController.java#L38)

**Automated coverage.** No dedicated automated assertion in the current suite.

### BR-022 — HTTP and form validation

Management requests require year/month redirect context and their declared form fields. Explicit rule failures and successful submissions use flash messages. Binding errors may be handled by Spring MVC. Assignment saves parse an ISO date during rest validation, while DELETE uses the supplied date as text. An invalid date or out-of-range numeric month can reach default error handling.

**Example.** A numeric month of `13` can throw during page rendering. A DELETE containing a nonmatching date string can return `NOT_FOUND`.

**Source.** [calendar](src/main/java/com/pufi/scheduler/CalendarController.java#L72), [deleteAssignment](src/main/java/com/pufi/scheduler/CalendarController.java#L209) and [validateTwentyFourHourRule](src/main/java/com/pufi/scheduler/CalendarController.java#L752)

**Automated coverage.** No dedicated automated assertion in the current suite.

### BR-023 — Browser calendar preferences

Clicking an employee name highlights the paired rows. Enabling the colorful theme reveals a palette selector on the calendar. The palette applies to interface accents on both pages, while shift and warning colors keep their existing meanings. Theme, palette and hidden-column preferences use local storage. Calendar month changes use page navigation. Mutation responses update the selected cell or reload the page for holiday toggles.

**Example.** Hiding an hours column changes the browser's view of the table and leaves assignment records intact.

**Source.** [summary visibility](src/main/resources/static/calendar.js#L519), [employee row highlighting](src/main/resources/static/calendar.js#L562) and [theme.js](src/main/resources/static/theme.js)

**Automated coverage.** [Calendar E2E](e2e/tests/calendar.spec.ts) verifies theme toggling, palette persistence, shared accents on the management page and selector visibility on a narrow viewport. Column preferences and highlighting remain uncovered.

### BR-024 — Shift display

Ordinary cells show hours with a decimal comma when needed and append `HO` for home office. Night and standby flags determine the corresponding display style. Vacation shows `SZ`. Both an empty cell and an unavailable assignment show `-`, but they have different styles and only the unavailable assignment has shift metadata and an explanatory tooltip.

**Example.** A 7.5-hour home-office assignment displays `7,5HO`. Clearing it displays the empty-cell marker and removes its assignment metadata.

**Source.** [clearCell and formatCellText](src/main/resources/static/calendar.js#L152) and [shift classes and tooltips](src/main/resources/static/calendar.js#L200)

**Automated coverage.** [Assignment E2E](e2e/tests/assignments.spec.ts) checks ordinary shift hours and the cleared cell display. Decimal, home-office and tooltip formatting remain uncovered.

### BR-025 — Shift picker order

Each picker starts with `Üres` (clear). Normal choices follow in this order: gold day shifts, purple night shifts and the gray `-` and `SZ` markers. Standby choices show blue day standby before light-blue night standby. Within each color group, choices are ordered by increasing hours, then by shift code using Hungarian alphabetical order. Each cell applies the same ordering to the available shift catalog.

**Example.** Gold options with codes `N6` (6 h), `A` (12 h) and `N12` (12 h) appear in that order. The gray group shows `-` (0 h) before `SZ` (8 h).

**Source.** [initializeShiftPickerOptions](src/main/resources/static/calendar.js#L404)

**Automated coverage.** [Shift picker E2E](e2e/tests/shift-picker.spec.ts) checks both rows, all color groups, hour and code ordering, and the same result across two employees and dates using newly created types.

### BR-026 — Automatic schedule preview and acceptance

The initial demonstration uses the displayed calendar month. In date order, it proposes at most one normal shift on each day without an existing normal work assignment. The first eligible employee by ID and shift by code are preferred. A candidate needs an empty normal cell and must satisfy the current two-day rest rule against existing and previously suggested work. The context includes the two adjacent dates on each side of the month. Existing assignments, standby, vacation and unavailable markers remain in place.

Preview and discard leave stored assignments unchanged. On acceptance, the server rebuilds the proposal against current data and inserts all rows in a single transaction only if it still matches. An outdated proposal requires a new preview. The first generator does not enforce staffing coverage, skills coverage or workload balancing.

**Example.** A day with existing normal work receives no proposal. On an otherwise eligible day, an employee with `SZ` keeps it, and another employee with an empty cell can receive the proposed shift.

**Source.** [ScheduleGenerator](src/main/java/com/pufi/scheduler/planning/ScheduleGenerator.java) and [SchedulePlanningService](src/main/java/com/pufi/scheduler/planning/SchedulePlanningService.java)

**Automated coverage.** [Planning integration tests](src/test/java/com/pufi/scheduler/planning/SchedulePlanningIntegrationTests.java) verify read-only preview, preservation, stale acceptance and rest across a month boundary. [Planning E2E](e2e/tests/schedule-planning.spec.ts) verifies opening, discarding and accepting the preview.

### BR-027 — Clear all assignments in a month

The calendar's monthly clear action names the displayed month and asks for confirmation before sending a deletion request. Confirmation deletes every employee's assignments in that calendar month, across both layers and including the normal `SZ` and `-` markers. The operation leaves other months, employees, shift types and special-day settings in place. Canceling leaves assignments unchanged.

**Example.** Clearing February 2040 deletes assignments dated February 1 through February 29, including saved vacation. January 31, March 1 and February 2041 are outside the deletion.

**Source.** [Calendar confirmation](src/main/resources/static/calendar.js) and [monthly deletion](src/main/java/com/pufi/scheduler/CalendarController.java)

**Automated coverage.** [Assignment integration tests](src/test/java/com/pufi/scheduler/AssignmentIntegrationTests.java) check the calendar boundaries, both layers, markers and retained records. [Monthly clear E2E](e2e/tests/month-clear.spec.ts) verifies the confirmation, cancellation and accepted deletion.

### BR-028 — Team profile scheduling

A team profile applies to the month displayed when opening automatic planning. New rows can use only the selected team's eligible work and standby types, with standby additionally requiring employee permission. Existing assignments are fixed, including dates on both sides of the month needed for rest validation. A saved `SZ` or `-` blocks new placement on its date in this planner. The planner also enforces [BR-014](#br-014--two-rest-days-after-a-24-hour-shift) and maintains independent normal and standby layers.

Configured day and night staffing minimums are required and count distinct eligible employees with applicable shifts. Weekday, weekend and holiday values are separate. A profile controls holiday precedence on a weekend, and an explicitly marked working day uses weekday treatment if it is not also a holiday. Elapsed rest is optional and applies between normal work shifts. Enter it as 0–24 hours. Fractional hours are rounded to the nearest whole minute, so 11.5 hours is stored as 690 minutes. After-shift calendar rest and free Sunday rules can be disabled, required, or weighted preferences. A preference contributes a penalty. Among equally scored schedules, the planner minimizes additional assignments.

A preview lists additions and counts unchanged assignments. Discard performs no write. Accept saves only additions if the stored input still matches the preview, in one transaction. Infeasible or invalid setups cannot be accepted. If a team is too small to meet its required coverage, the calendar reports that no solution exists and preserves the existing roster.

**Example.** A team that needs one day employee can meet that minimum on a date with a manually assigned qualifying shift. That assignment stays in place. The planner can propose shifts on other dates using only the selected team's eligible members.

**Source.** [TeamPlanningInput](src/main/java/com/pufi/scheduler/planning/TeamPlanningInput.java), [TeamSchedulePlanningService](src/main/java/com/pufi/scheduler/planning/TeamSchedulePlanningService.java), and [CP-SAT planner](src/main/java/com/pufi/scheduler/pilot/CpSatPlanner.java)

**Automated coverage.** [Planning E2E](e2e/tests/schedule-planning.spec.ts) exercises team and profile selection, preservation, discard, stale acceptance, successful acceptance, and infeasible staffing. [Solver acceptance tests](planning-pilot/src/test/java/com/pufi/scheduler/pilot/CpSatPlannerAcceptanceTests.java) exercise rule policies and boundary conditions on synthetic rosters.

### BR-029 — Minimum daily office staffing

A team profile can require a different minimum number of employees working in the office on weekdays, weekends and holidays. The rule uses the same calendar classification and holiday precedence as general staffing. An empty field or zero disables the minimum for that day type. The rule counts distinct employees assigned to normal office work on that roster date, including qualifying fixed assignments. Home office, standby, vacation and unavailability do not count. An office assignment can also contribute to the general day or night minimum when the shift type is configured to do so.

**Example.** With a weekday general day minimum of one and an office minimum of two, a home-office assignment can satisfy the general minimum. The roster still needs two employees assigned to office work. If only one employee is eligible for office work, the profile is infeasible.

**Source.** [StaffingRule](src/main/java/com/pufi/scheduler/pilot/StaffingRule.java), [TeamPlanningInput](src/main/java/com/pufi/scheduler/planning/TeamPlanningInput.java) and [PlanningRules](src/main/java/com/pufi/scheduler/planning/PlanningRules.java).

**Automated coverage.** [Solver acceptance tests](planning-pilot/src/test/java/com/pufi/scheduler/pilot/CpSatPlannerAcceptanceTests.java) distinguish general and office staffing, verify fixed office work and exercise weekend, holiday and working-day classification. [Profile E2E](e2e/tests/planning-profiles.spec.ts) verifies saved settings and clearing a field. [Planning E2E](e2e/tests/schedule-planning.spec.ts) verifies rejection when the available workers cannot meet the office minimum.

### BR-030 — Standby coverage

The profile can require separate day and night standby coverage for weekdays, weekends and holidays. Each configured day type selects the standby types that the solver can propose and count toward its minimum. Existing qualifying standby counts, and the solver preserves existing rows. Employee standby permission and shift eligibility both apply. A shift that covers both periods may count for both. Blank minimums are zero, and leaving a day type entirely unset retains its previous standby behavior.

**Example.** A weekday profile can require one daytime standby of a selected type and a weekend profile can require one 24-hour standby covering both periods. An existing eligible daytime standby satisfies that weekday requirement.

**Source.** [StaffingRule](src/main/java/com/pufi/scheduler/pilot/StaffingRule.java), [PlanningModel](src/main/java/com/pufi/scheduler/pilot/PlanningModel.java), and [TeamPlanningInput](src/main/java/com/pufi/scheduler/planning/TeamPlanningInput.java).

**Automated coverage.** The solver acceptance suite exercises fixed standby, both periods, day-type configuration and infeasible coverage without eligible employees. The profile browser test verifies the minimum and selected standby type persist.

### BR-031 — Monthly standby limit

A team profile can cap each employee's standby hours for the month being planned. Fixed and proposed standby use the configured standby minutes of their shift types. The entire shift is charged to its roster date, and adjacent months are excluded from this total. An empty field disables the limit. A value of zero permits only zero credited standby minutes.

**Example.** A cap of 48 hours permits two 24-hour standby shifts. If fixed standby already uses 48 hours, the solver cannot allocate any additional positive standby hours to that employee.

**Source.** [MonthlyStandbyRule](src/main/java/com/pufi/scheduler/pilot/MonthlyStandbyRule.java). The solver acceptance tests verify the exact limit, a one-minute excess and adjacent-month exclusion. The profile browser test verifies persistence.

### BR-032 — Monthly work-hour target and bounds

For each employee, the solver multiplies the month's workdays by the profile's hours per workday. Weekday holidays are excluded and designated working Saturdays or Sundays are included. The profile's shortfall and excess set required bounds around that target. The solver prefers to reduce the deviation from the target within those bounds. Credited work and the system vacation credit count in full on the roster date. Standby and dates outside the planning month do not count. A blank workday target disables this rule. Blank tolerances become zero when a target is set.

**Example.** A profile with 8 hours per workday and 32 hours of tolerance on either side requires 136–200 hours in a month with 21 workdays, with 168 hours as its target.

**Source.** [MonthlyWorkRule](src/main/java/com/pufi/scheduler/pilot/MonthlyWorkRule.java). The solver acceptance tests cover holiday and substitute workday treatment, fixed work, vacation credit, standby and month boundaries. The profile browser test verifies persistence.

### BR-033 — Shift duration and consecutive rest

The profile can set the maximum nominal duration of a normal work shift and the minimum total of two consecutive rest gaps between three normal work shifts. The duration limit uses local clock times, and the rest gaps use elapsed time in the scheduling time zone. Fixed work adjacent to the planning month participates when a triplet includes the target month. Blank fields disable the corresponding limit.

**Example.** A minimum of 22 hours permits two gaps of 8 and 14 hours, while gaps of 8 and 13 hours make that sequence infeasible. The calculation continues across December and January.

**Source.** [ShiftLimitsRule](src/main/java/com/pufi/scheduler/pilot/ShiftLimitsRule.java). Solver tests cover the exact year-boundary rest threshold, and the profile browser test verifies stored values.

### BR-034 — Monthly office-hours indicator

The calendar shows each employee's credited office hours and their rounded share of credited normal work for the displayed month. It excludes standby, vacation, unavailable entries and dates outside the month. When there is no credited work or a normal assignment lacks a configured credit, the indicator shows a dash with an explanation. The legacy HO summary continues to use its existing calculation.

**Example.** An office type credited with 8 hours and a remote type credited with 4 hours display `8 ó / 67%`. Vacation and standby leave that ratio unchanged.

**Source.** [Assignment](src/main/java/com/pufi/scheduler/Assignment.java) and [calendar summary](src/main/resources/static/calendar.js). The calendar browser test verifies the empty month, immediate changes, exclusion rules and reload.

### BR-035 — Monthly office-hours requirement

For each employee, the solver requires the office share of credited normal work to reach the profile target minus its allowed downside in percentage points. The same normal work minutes are used as in the calendar indicator. A month without credited work has no ratio requirement. The target breaks ties between plans with the same primary penalties and number of additions. Shares above the target are allowed. A blank target disables the rule.

**Example.** A 60% target with 5 percentage points of tolerance requires at least 55%. A schedule with 55% can be saved, while 54% is infeasible. The solver can prefer 60% over 55% when both need the same number of shifts.

**Source.** [OfficeShareRule](src/main/java/com/pufi/scheduler/pilot/OfficeShareRule.java). Solver tests cover the hard floor, the tie-break and months without work. The profile browser test verifies target and tolerance persistence.

### BR-036 — Monthly workload balance

The profile can set independent weights for credited work minutes and the number of normal work shifts. The solver minimizes the weighted differences between the most- and least-loaded team member among otherwise equal plans. Existing and proposed normal work for the month count. Standby and rest markers do not count, and this preference does not add shifts solely to improve balance. Blank or zero weights disable the corresponding preference.

**Example.** Twenty identical required shifts can be shared as ten shifts per employee if two employees have the same eligibility and availability.

**Source.** [WorkloadBalanceRule](src/main/java/com/pufi/scheduler/pilot/WorkloadBalanceRule.java). The solver acceptance test verifies redistribution, fixed work preservation and the number of additions.

### BR-037 — Multi-month weekend workload balance

The team profile selects the number of months, including the planning month, and weights for normal Saturday and Sunday work minutes and shifts. Previously saved weekend work contributes fixed totals for current team members. The solver prefers to reduce the differences between team members without increasing the number of new assignments for this preference. Blank or zero weights disable the corresponding preference.

**Example.** If one of two eligible employees already worked two weekend shifts in the prior month, splitting eight new weekend shifts as three and five gives both five across the two months.

**Source.** [WorkloadBalanceRule](src/main/java/com/pufi/scheduler/pilot/WorkloadBalanceRule.java). Solver tests distinguish eligible history from work outside the lookback and from a weekday. The profile browser test verifies the window and weights.

### BR-038 — Weekly work and continuous rest

An enabled weekly profile uses consecutive fixed-length periods of full calendar months measured from its configured starting month. Dates before that starting month are outside the weekly policy. Previously saved weekly settings without a starting month retain their rolling period until edited. Average weekly work is credited normal work divided by the calendar days in that period and multiplied by seven. The solver checks the required continuous rest for each Monday–Sunday week touching the planning month. An optional average rest threshold considers complete Monday–Sunday weeks inside the reference period. A profile can make standby interrupt rest. Known assignments in other months of the fixed period count, including assignments in a later month. Empty future dates are available for the current solve and are checked again when that month is planned. Known assignments across the month boundary are included where they overlap a relevant week. Blank or zero thresholds disable the individual check.

**Example.** If the longest uninterrupted gap between work intervals is 40 hours, the week meets a 40-hour minimum. Seven separate gaps of 10 hours cannot meet that minimum.

**Source.** [WeeklyLimitsRule](src/main/java/com/pufi/scheduler/pilot/WeeklyLimitsRule.java). Solver tests cover the year boundary, exact continuous rest and averaging. The profile browser test verifies the settings persist.

### BR-039 — Explain a definite staffing shortage in the preview

When the model proves a staffing shortage from eligibility and fixed assignments, the infeasible preview shows the earliest affected date, the day/night, office or standby requirement, the minimum, and an upper bound on the number of available employees. When no definite staffing shortage is available, the preview can use the fixed-cap check (BR-045) or identify a conflicting set of rule groups (BR-046). An unknown solver result remains separate from an infeasible result.

**Example.** If the office minimum on February 1 is two and at most one employee can work in the office, the preview identifies the date, office rule and counts and keeps acceptance disabled.

**Source.** [StaffingRule](src/main/java/com/pufi/scheduler/pilot/StaffingRule.java) and [SchedulePlanningController](src/main/java/com/pufi/scheduler/planning/SchedulePlanningController.java). Solver and browser tests verify the diagnosis and preservation of existing assignments.

### BR-040 — Monthly count by shift type

A team profile can set a required monthly maximum per employee for each normal or standby shift type. Existing and proposed rows of that type count together on their roster dates. Rows outside the planned month, vacation and unavailability do not count. A blank field leaves a type unconstrained. Zero permits no assignment of that type under this profile. Limits use stable shift type IDs, so a code rename preserves the configuration.

**Example.** With a maximum of two for a standby type, one saved instance leaves room for one more in that month. Two saved instances remain in place. If existing rows exceed the limit, the preview is infeasible and leaves those rows in place.

**Source.** [ShiftLimitsRule](src/main/java/com/pufi/scheduler/pilot/ShiftLimitsRule.java) and [TeamRuleProfile](src/main/java/com/pufi/scheduler/planning/TeamRuleProfile.java). Acceptance tests cover the exact limit, adjacent months, independent types, per-person allocation and preservation when existing shifts exceed a limit.

### BR-041 — Monthly standby workload balance

The team profile can weight the difference between the highest and lowest standby workload among eligible employees. The solver measures configured standby minutes from fixed and proposed rows on roster dates in the planning month. Employees must have standby permission and a usable positive-hour standby type in that month. This preference breaks ties between plans with the same primary penalties and number of additions. An empty field or zero disables it.

**Example.** If one of two eligible employees already has eight standby hours and two four-hour standbys remain, giving both new shifts to the other employee brings them to eight hours each, if all required rules allow it.

**Source.** [WorkloadBalanceRule](src/main/java/com/pufi/scheduler/pilot/WorkloadBalanceRule.java). The solver acceptance test verifies balance by hours, eligibility, fixed work, exclusion of adjacent months and the number of additions. The browser test verifies the weight can be saved and cleared.

### BR-042 — Daily and period skill coverage

A team profile can require a number of people with a given catalog skill on every roster date, with separate day and night minima. Only normal work by an employee with the skill counts. Period requirements use the shift type's day and night coverage flags. An employee can cover multiple skills they hold, with each person counted once per skill and period. Existing qualifying rows count. Blank fields and zero deactivate the corresponding minimum.

**Example.** A daily minimum of two for Support requires two distinct people with that skill. A separate night minimum of one additionally requires a Support-skilled worker in a normal shift flagged for night coverage.

**Source.** [StaffingRule](src/main/java/com/pufi/scheduler/pilot/StaffingRule.java) and [TeamRuleProfile](src/main/java/com/pufi/scheduler/planning/TeamRuleProfile.java). Tests cover qualifying work, standby exclusion, fixed rows, infeasibility and profile persistence.

### BR-043 — Weekly rest-day accounting

A profile selects either continuous weekly rest or a minimum count of full calendar rest days. An active day-count minimum applies to each Monday–Sunday week touching the planned month. Actual work crossing midnight occupies both dates it overlaps. Standby and vacation can independently count as rest under the profile. Known assignments on both sides of the month count. Existing information on future dates is used, and empty future dates are checked again when that month is planned. The weekly average work cap and the other shift-rest rules may still apply in either mode.

**Example.** A Sunday night shift ending Monday at 08:00 prevents Monday from counting as a rest day even when Monday's normal cell is empty.

**Source.** [RestDaysRule](src/main/java/com/pufi/scheduler/pilot/RestDaysRule.java) and [TeamPlanningInput](src/main/java/com/pufi/scheduler/planning/TeamPlanningInput.java). Solver tests cover the full-day boundary and profile switches. The profile browser test verifies the mode and policy persist.

### BR-044 — Monthly rest-day minimum

In rest-day accounting mode, a profile can require a separate monthly minimum of full civil dates off. It uses the same work, standby and vacation treatment as the weekly count, and applies to dates within the target month. The monthly minimum can be active on its own or together with the weekly day count.

**Example.** In a 29-day February, work that spills in from January 31 and work starting on February 29 occupy two dates within the month, leaving 27 full dates off if all other dates are free.

**Source.** [RestDaysRule](src/main/java/com/pufi/scheduler/pilot/RestDaysRule.java). The solver acceptance tests cover leap-month boundaries and the browser suite covers profile persistence and an infeasible occupied month.

### BR-045 — Explain fixed assignments exceeding a monthly cap

When fixed assignments already exceed a monthly per-type count or standby-hour cap, the infeasible preview can identify the employee and show the recorded and permitted totals. Count violations also name the shift type. The check uses the planned month, and the preview leaves existing rows unchanged.

**Example.** A worker with 28 fixed instances of a shift type and a cap of 27 sees both numbers beside the worker and shift type.

**Source.** [MonthlyStandbyRule](src/main/java/com/pufi/scheduler/pilot/MonthlyStandbyRule.java), [ShiftLimitsRule](src/main/java/com/pufi/scheduler/pilot/ShiftLimitsRule.java) and [SchedulePlanningController](src/main/java/com/pufi/scheduler/planning/SchedulePlanningController.java). Solver and browser tests cover fixed rows, exact totals and blocked acceptance.

### BR-046 — Explain interacting mandatory rule groups

When a plan is infeasible and no direct staffing shortage or fixed monthly cap was found, a second, time-limited CP-SAT feasibility pass keeps the fixed assignments and identifies a sufficient set of conflicting hard-rule groups. The preview names these groups when available. It retains the general message if no diagnosed groups are available within the limit. The group set can be non-minimal. A feasible or unknown preview does not run this second pass.

**Example.** A day staffing minimum and a monthly rest-day minimum that permits no work can each be feasible alone. Together they are infeasible, and the preview can list both requirements.

**Source.** [CpSatPlanner](src/main/java/com/pufi/scheduler/pilot/CpSatPlanner.java) and [PlanningModel](src/main/java/com/pufi/scheduler/pilot/PlanningModel.java). Solver tests distinguish separately feasible rules from their conflict. The browser test verifies the localized explanation and disabled acceptance.

### BR-047 — Written work agreements

The employee editor records a document reference, an inclusive effective start and optional last date, and separate permissions for extended normal shifts and elevated weekly hours. At least one permission is required. Withdrawal makes the agreement ineffective from the specified date and preserves the record. The original signed document remains in the external filing system.

**Source.** [WorkAgreement](src/main/java/com/pufi/scheduler/planning/WorkAgreement.java) and [WorkAgreementController](src/main/java/com/pufi/scheduler/planning/WorkAgreementController.java). The browser test checks validation, persistence and revocation.

### BR-048 — Authorization for 24-hour normal shifts

A 24-hour normal shift requires both the worker's eligibility for the shift type and one extended-shift agreement covering every local date touched by the assignment. Configured start/end times determine nominal duration. Legacy types without times use the calendar duration and require coverage through the next date. An assignment ending exactly at midnight does not occupy the subsequent date. The manual calendar, demo generator, and team planner apply this check to new placements. A catalog change that would introduce an unauthorized 24-hour normal assignment is rejected. The team planner reports unauthorized fixed 24-hour normal assignments in the planned month and preserves those rows. Acceptance rechecks the effective authorization. Standby uses its established rules.

**Source.** [ExtendedShiftEligibility](src/main/java/com/pufi/scheduler/planning/ExtendedShiftEligibility.java). Integration tests cover expiry at a year boundary, catalog changes, a permitted preview, and withdrawal before acceptance.

### BR-049 — Elevated weekly average work limit

A team profile can configure an optional elevated weekly average work limit above its base limit. The planner uses the elevated value for an employee only if one agreement with the weekly-hours permission covers the entire fixed reference period, from the first through the last day. A partial agreement, a withdrawal effective within the period, or a permission for only extended shifts leaves the employee on the base limit. Known work across the reference period is accounted for using the established roster-date rules. The effective limit is rechecked when accepting a preview.

**Source.** [TeamSchedulePlanningService](src/main/java/com/pufi/scheduler/planning/TeamSchedulePlanningService.java) and [WeeklyLimitsRule](src/main/java/com/pufi/scheduler/pilot/WeeklyLimitsRule.java). The integration test verifies a full two-month period, partial permission, independent flags, and withdrawal on the last day.

### BR-050 — Activate rule groups per profile

Each configurable profile group has an “Apply rule” switch. Switching off a group preserves its values and choices. The planner skips its constraints, preferences and shift selections. Switching on the group makes its values available for editing and applies them after a valid save. Existing profiles retain their original modes and values. Global rules such as mandatory two-day rest and extended-shift authorization continue to apply.

The weekday, weekend and holiday standby groups are independent. The weekly rest group retains the choice of continuous rest or counting rest days. Weekly work and continuous weekly rest can use the same reference period. Holiday precedence is shared across coverage groups.

**Example.** A weekday standby minimum of two with a selected shift type can be switched off and saved. The profile keeps both settings. After the group is re-enabled and saved, generation requires the two staff members again.

**Source and coverage.** [TeamRuleProfile](src/main/java/com/pufi/scheduler/planning/TeamRuleProfile.java), [TeamPlanningInput](src/main/java/com/pufi/scheduler/planning/TeamPlanningInput.java), [CP-SAT acceptance tests](planning-pilot/src/test/java/com/pufi/scheduler/pilot/CombinedPlanningAcceptanceTests.java) and [profile browser tests](e2e/tests/planning-profiles.spec.ts).

### BR-051 — Validate and save the complete profile

The server validates active settings together, including dependency checks and contradictions it can prove from the configuration. The editor lists the affected groups, fields, submitted values and reasons in Hungarian. A rejected or rolled-back save leaves the persisted profile intact. If the editor cannot confirm a save, the draft stays open. A saved change to activation invalidates an outstanding preview. The planner diagnoses feasibility for a specific month using the team, eligible shift types, holidays and existing assignments.

**Example.** A seven-day weekly rest minimum and a positive office headcount on all day types conflict at save time. A valid office minimum that exceeds the number of eligible staff on a particular date is reported during generation.

**Source and coverage.** [PlanningProfileValidation](src/main/java/com/pufi/scheduler/planning/PlanningProfileValidation.java), [profile integration tests](src/test/java/com/pufi/scheduler/planning/SchedulePlanningIntegrationTests.java) and [profile browser tests](e2e/tests/planning-profiles.spec.ts).

## Unresolved product questions

- The stored vacation allocation and selected-month balance do not establish an annual accounting policy. Carryover, cross-month deduction and approval requirements need a product decision.
- Editing assigned shift types currently affects historical output. Whether historical assignments should keep a snapshot or follow catalog corrections needs a product decision.
- The holiday defaults are application data. Legal working-day substitutions, enforceable scheduling policies and additional holiday types require approved requirements.
- The desired handling of unknown assignment layers, duplicate skill selections, invalid dates and direct API writes outside the displayed month is undocumented. The entries above describe the current behavior. Changes to those rules require approval under [AGENTS.md](AGENTS.md).

Potential engineering work is tracked in [TODO.md](TODO.md).
