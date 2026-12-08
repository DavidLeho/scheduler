# Scheduler architecture

Scheduler is a single Spring Boot web application. Spring MVC handles HTML, form submissions, JSON and the Excel download. Thymeleaf renders page structure and the available shifts. Browser JavaScript fills assignment cells, performs asynchronous edits and recalculates calendar summaries.

```mermaid
flowchart LR
    Browser["Browser: Thymeleaf HTML, CSS and JavaScript"]
    MVC["Spring MVC"]
    Calendar["CalendarController"]
    Planning["SchedulePlanningController and service"]
    Generator["ScheduleGenerator"]
    Rules["AssignmentRule implementations"]
    Export["ExcelExportController"]
    Views["Thymeleaf templates"]
    Repos["Spring Data JPA repositories"]
    H2[("Embedded H2")]
    Browser -->|"Page, form or fetch request"| MVC
    MVC --> Calendar
    MVC --> Planning
    MVC --> Export
    Calendar --> Views
    Views -->|"Rendered HTML"| Browser
    Calendar -->|"HTML, JSON, text or redirect"| Browser
    Export -->|"Apache POI workbook"| Browser
    Calendar --> Repos
    Calendar --> Rules
    Planning --> Repos
    Planning --> Generator
    Generator --> Rules
    Export --> Repos
    Repos -->|"Hibernate / JDBC"| H2
```

## Repository structure

```text
.
├── pom.xml, mvnw, mvnw.cmd, .mvn/wrapper/
├── src/main/java/com/pufi/scheduler/
│   └── planning/                  preview, generator, and candidate rules
├── src/main/resources/
│   ├── application.properties
│   ├── assignment-constraints.sql
│   ├── templates/                 calendar.html, manage.html
│   └── static/                    CSS, calendar.js, theme.js
├── src/test/java/com/pufi/scheduler/
├── e2e/                           Playwright config, fixtures, page objects and specs
├── data/                          Local runtime files, ignored
└── target/                        Build output and test reports, ignored
```

## Backend components

| Component | Responsibility |
| --- | --- |
| [SchedulerApplication](src/main/java/com/pufi/scheduler/SchedulerApplication.java) | Spring Boot entry point and component discovery. |
| [CalendarController](src/main/java/com/pufi/scheduler/CalendarController.java) | Calendar and management models, startup seed records, form validation, assignment operations and rest rules, special-day toggles and default holiday persistence. It calls repositories directly. |
| [SchedulePlanningController](src/main/java/com/pufi/scheduler/planning/SchedulePlanningController.java) and [SchedulePlanningService](src/main/java/com/pufi/scheduler/planning/SchedulePlanningService.java) | Read-only monthly preview and transactional application of a still-current proposal. |
| [ScheduleGenerator](src/main/java/com/pufi/scheduler/planning/ScheduleGenerator.java) and `planning/rules/` | Deterministic candidate selection and independent rule checks against a planning context. The two-day rest rule is also used by manual assignment and shift catalog writes. |
| [ExcelExportController](src/main/java/com/pufi/scheduler/ExcelExportController.java) | Reads four repositories and builds an OOXML attachment in memory with Apache POI. |
| [H2ConsoleConfig](src/main/java/com/pufi/scheduler/H2ConsoleConfig.java) | Registers the H2 Jakarta servlet at `/h2-console/*`. |
| `EmployeeRepository` | Employee CRUD, case-insensitive name checks and employee-level pessimistic lock for assignment writes. |
| `AssignmentRepository` | Assignment CRUD, lookup by employee/date/layer and lookup of all assignments for one employee. |
| `ShiftTypeRepository`, `SkillRepository` | Catalog CRUD and code/name lookups. |
| `SpecialDayRepository` | Special-day CRUD and single-date or date-set lookup. |
| `AssignmentRequest`, `SpecialDayRequest` | JSON request binding classes. |
| `ScheduleDay`, `HolidayDefaults` | Calendar day view data and default holiday calculation. `CalendarDay` is a separate class and is not used by the current calendar route. |

## Frontend

- [calendar.html](src/main/resources/templates/calendar.html) renders navigation, day headers, paired employee rows, shift picker options and summary columns. Assignment cells carry employee ID, date, layer and selected-month metadata.
- [calendar.js](src/main/resources/static/calendar.js) loads assignments, associates each with a cell, sends writes and deletes, recomputes summaries and manages highlighting, holiday toggles, month selection and column preferences.
- [schedule-planning.js](src/main/resources/static/schedule-planning.js) opens a preview dialog for the displayed month, renders suggestions and submits them only when accepted.
- [manage.html](src/main/resources/templates/manage.html) renders employee, skill and shift-type forms and the Excel download link. Forms submit normally and receive flash feedback after redirect.
- [base.css](src/main/resources/static/base.css) provides shared values and theme styles, while `calendar.css` and `manage.css` own page-specific layout. [theme.js](src/main/resources/static/theme.js) and early template scripts apply the theme using browser local storage. Column preferences are also local to the browser.

## Database schema

This describes the schema produced by the entity mappings and startup SQL, cross-checked against the DDL emitted by the isolated H2 test run. All five entity tables have a generated `BIGINT` identity primary key named `id`. Text columns shown below are `VARCHAR(255)` by default.

| Table | Remaining columns and constraints |
| --- | --- |
| `employee` | `name` and required integer `vacation_hours`. Name uniqueness is checked by the controller and repository. |
| `employee_skills` | Required `employee_id` FK to `employee` and `skills` text. The element collection stores skill names without a foreign key to the catalog or a separate row ID. |
| `skill` | Unique `name` and `description`. |
| `shift_type` | Unique `code`, `description`, required double-precision `hours` and required boolean `night`, `standby` and `home_office`. |
| `assignment` | Nullable `employee_id` and `shift_type_id` FKs, plus `assignment_date` and `assignment_layer` text. Startup SQL adds `uk_assignment_employee_date_layer` using `UNIQUE NULLS NOT DISTINCT` on employee, date and layer. |
| `special_day` | Unique `special_date`, plus `name` and `day_type`. Dates are independent of assignments. |

Normal writes supply valid employee and shift references and canonical layer values. The unique constraint detects duplicate tuples, including identical tuples with nulls, while the schema still permits nullable assignment fields and does not constrain the layer to a fixed set. [Assignment SQL](src/main/resources/assignment-constraints.sql)

```mermaid
erDiagram
    EMPLOYEE o|--o{ ASSIGNMENT : "employee_id"
    SHIFT_TYPE o|--o{ ASSIGNMENT : "shift_type_id"
    EMPLOYEE ||--o{ EMPLOYEE_SKILLS : "employee_id"
    EMPLOYEE {
        bigint id PK
        varchar name
        int vacation_hours
    }
    EMPLOYEE_SKILLS {
        bigint employee_id FK
        varchar skills
    }
    ASSIGNMENT {
        bigint id PK
        bigint employee_id FK
        bigint shift_type_id FK
        varchar assignment_date
        varchar assignment_layer
    }
    SHIFT_TYPE {
        bigint id PK
        varchar code UK
        double hours
        boolean standby
    }
    SKILL {
        bigint id PK
        varchar name UK
        varchar description
    }
    SPECIAL_DAY {
        bigint id PK
        varchar special_date UK
        varchar name
        varchar day_type
    }
```

## HTTP endpoints

| Method and path | Input | Output |
| --- | --- | --- |
| `GET /` | Optional integer `year` and `month` | Calendar HTML. Opening the calendar can insert missing default holidays. |
| `GET /manage` | Optional integer `year` and `month` | Management HTML with current catalog records. |
| `GET /assignments` | None | JSON array of all assignments, projected through entity getters. |
| `POST /assignments` | JSON `employeeId`, `date`, `shiftTypeId`, optional `assignmentLayer` | Text token such as `CREATED`, `UPDATED` or a validation result. |
| `DELETE /assignments` | Query `employeeId`, `date`, optional `assignmentLayer` | Text `OK`, `NOT_FOUND` or `EMPLOYEE_NOT_FOUND`. |
| `DELETE /assignments/month` | Displayed `year` and `month` | Number of deleted assignment rows, or `400` for an invalid month. |
| `GET /schedule-planning/preview` | Visible `year` and `month` | JSON containing year, month, skipped-day count and suggested rows. |
| `POST /schedule-planning/apply` | The preview JSON | `204` after an atomic insert, `409` if the proposal has changed or `400` for invalid input. |
| `POST /planning-profiles` | URL-encoded profile draft, including switch states and inactive group values | With `Accept: application/json`, `200` with the redirect destination or `400` with the validation errors. The traditional form response uses a redirect and flash message. |
| `POST /special-days/toggle-holiday` | JSON `date` | Text `OK` after persistence. |
| `POST /employees`, `/employees/update` | Form `name`, `vacationHours`, optional repeated `selectedSkills`, plus `id` for update | Management redirect with flash feedback. |
| `POST /employees/delete` | Form `id` | Management redirect with flash feedback. |
| `POST /shift-types`, `/shift-types/update` | Form `code`, `hours`, optional `description` and checkbox parameters `night`, `standby` and `homeOffice`, plus `id` for update | Management redirect with flash feedback. |
| `POST /shift-types/delete` | Form `id` | Management redirect with flash feedback. |
| `POST /skills` | Form `skillName` and optional `skillDescription` | Management redirect with flash feedback. |
| `POST /skills/description` | Form `id` and `skillDescription` | Management redirect with flash feedback. |
| `POST /skills/delete` | Form `skillName` | Management redirect with flash feedback. |
| `GET /export/excel` | None | XLSX attachment named `scheduler-export.xlsx`. |
| `/h2-console/*` | H2 console servlet routes | Development database console. |

All management POST forms include integer `year` and `month` for the redirect. The assignment list exposes `id`, `employeeId`, `employeeName`, `date`, `assignmentLayer`, `shiftTypeId`, `shiftCode`, `hours`, `night`, `standby`, `homeOffice`, `shiftDescription` and `shiftDisplayText`. A representative save body is `{"employeeId":1,"date":"2026-11-30","shiftTypeId":2,"assignmentLayer":"NORMAL"}` using illustrative IDs.

## Request and response flows

### Calendar read

```mermaid
sequenceDiagram
    participant B as Browser
    participant C as CalendarController
    participant H as H2 through JPA
    B->>C: GET /?year=2026&month=11
    C->>H: Ensure default holidays and load calendar model
    C-->>B: Thymeleaf HTML and data attributes
    B->>C: GET /assignments
    C->>H: Find all assignments
    C-->>B: JSON array
    Note over B: Match cells by employee, date and layer and recalculate summaries
```

### Assignment write

```mermaid
sequenceDiagram
    participant B as Browser
    participant C as CalendarController transaction
    participant H as H2 through JPA
    B->>C: POST /assignments
    C->>H: Lock shift type and employee rows
    C->>H: Check rest windows and find matching layer
    alt Allowed
        C->>H: Insert or change managed assignment in place
        H-->>C: Flush and commit with unique constraint
        C-->>B: CREATED or UPDATED
        Note over B: Update cell, totals and rest locks
    else Rejected by a rule
        C-->>B: Text validation token
        Note over B: Keep current cell and show message
    end
```

## Transactions and concurrency

The planning preview reads assignments for the selected month and the two rest-context days on either side. It keeps candidate rows in memory. On apply, the service locks the proposed shift types and then employees in ID order, using the same lock order as manual assignment writes. It rebuilds the preview and saves only if the submitted proposal still matches the server result. Repeated or stale submissions do not overwrite assignments.

The generator calls the injected `AssignmentRule` implementations for each candidate. Accepted candidates enter the context before later candidates are evaluated. To add a future rule that can reject a single placement, implement and test another `AssignmentRule`. A requirement that evaluates a completed plan, such as daily skill coverage, needs a separate validation phase. Future optimization can rank valid plans independently of candidate validation.

Assignment POST and DELETE have controller-level `@Transactional` boundaries and pessimistically lock the affected employee. POST locks the selected shift type first to coordinate with updates to its hours. JPA flushes changes to an existing managed row at transaction completion. The database constraint also guards against duplicate tuples from other write paths.

Monthly clearing locks employee rows in the same ID order as planning acceptance. One bulk delete targets the exact calendar dates of the selected month.

Shift-type edits lock the type in a transaction. Promotion to 24 hours additionally locks the affected employees in ID order and validates both rest days before applying changes. Employee deletion and skill removal span multiple repository operations without a surrounding controller transaction. Export reads the repositories separately and has no guaranteed cross-sheet snapshot.

## Validation and error handling

- Spring MVC binds JSON or form/query parameters. Required form fields and incompatible input types can fail during binding.
- Controller assignment checks on a successfully bound request return HTTP 200 with plain-text business tokens. `POST /assignments` can return `EMPLOYEE_NOT_FOUND`, `SHIFT_TYPE_NOT_FOUND`, `STANDBY_ONLY_ALLOWED_IN_STANDBY_ROW` or `NORMAL_ONLY_ALLOWED_IN_NORMAL_ROW`. Rest failures use `REST_REQUIRED_AFTER_24H|date|layer` for a previous 24-hour shift or `REST_CONFLICT_AFTER_24H|date|layer` for a conflicting future assignment.
- Date parsing, invalid numeric month ranges or persistence failures can escape controller business handling. The repository has no application-wide error adapter for these cases. Assignment DELETE compares the provided date as text.
- Management handlers report explicit validation failures in Hungarian flash messages. The calendar recognizes known tokens and reports many transport or decoding failures only in the browser console. [Business rules](BUSINESS_RULES.md)

## Configuration and security

[Application properties](src/main/resources/application.properties) configure file-backed H2, `sa` with an empty password, SQL logging and Hibernate `ddl-auto=update`. SQL initialization runs after Hibernate, always includes the assignment constraint script and fails on SQL errors. Tests override the datasource and schema mode. The [README](README.md#database) explains the working-directory dependency.

The project has no application-level authentication, authorization or configured CSRF protection. The console servlet is explicitly registered, so changing only the Spring Boot console setting should not be assumed to remove it. The assignment list and workbook contain employee-related data. Assess access controls and deployment configuration before any shared deployment.

## Team planning configuration

- `PlanningTeam` groups employees for automatic planning. Membership is optional for existing employees.
- `TeamRuleProfile` belongs to one team. Embedded `PlanningRules` hold typed scalar settings. Collection tables hold skill coverage, monthly shift caps, shift selections and disabled rule groups. After-shift and Sunday rules retain their off, required and weighted preference modes.
- Hibernate adds `team_rule_profile_disabled_groups` with a profile foreign key and unique profile/group pair. Group IDs are stored by enum name. A profile with no rows in this table keeps its existing behavior, including the individual meaning of blank fields and zeroes.
- An employee's selected shift IDs and standby eligibility are separate from their skills. They do not change manual assignment permissions.
- Hibernate adds the team, profile and shift ID collection tables plus nullable employee planning fields. Existing employees remain unassigned to a planning team until configured.
- The management page uses `GET /manage?section=profiles`. [The profile editor script](src/main/resources/static/planning-profile-editor.js) posts the draft to `/planning-profiles` and keeps the inputs in the DOM until a successful response. [PlanningProfileForm](src/main/java/com/pufi/scheduler/planning/PlanningProfileForm.java) binds the draft and keeps the prior typed value if an inactive field cannot be converted. [PlanningProfileValidation](src/main/java/com/pufi/scheduler/planning/PlanningProfileValidation.java) collects configuration errors and the controller logs their fields and reasons. A valid update saves settings and switches together in one transaction. See [BR-050 and BR-051](BUSINESS_RULES.md#br-050--activate-rule-groups-per-profile).

## Team planning request flow

```mermaid
sequenceDiagram
    participant UI as Calendar dialog
    participant API as SchedulePlanningController
    participant DB as Schedule data
    participant Solver as CP-SAT
    UI->>API: GET team-preview (month, team, profile)
    API->>DB: Read team, profile, shifts, dates and fixed assignments
    API->>Solver: Solve against the profile and existing rest invariant
    Solver-->>API: Result status and month placements
    API-->>UI: Preview, unchanged count and acceptance token
    opt Accept
        UI->>API: POST team-apply (token)
        API->>DB: Lock and recheck relevant inputs
        DB-->>API: Current state
        API->>DB: Insert proposed additions atomically if inputs match
        API-->>UI: 204 saved or 409 outdated
    end
```

- [TeamPlanningInput](src/main/java/com/pufi/scheduler/planning/TeamPlanningInput.java) maps active settings and shift details to the engine. It removes disabled constraints, objective weights and shift references from the effective input used for both preview and acceptance. A configured team's employees and adjacent fixed assignments are inputs to the solver. The engine is shared with the separate acceptance project.
- [TeamSchedulePlanningService](src/main/java/com/pufi/scheduler/planning/TeamSchedulePlanningService.java) creates a read-only snapshot and constrains two-day rest using the same duration check as manual scheduling. A timed shift needs start and end times and the applicable work or standby accounting. The planning zone defaults to `Europe/Budapest` and can be overridden with `scheduler.planning.zone`.
- One pending team preview is retained per HTTP session. The client sends its token only. On acceptance, the service locks the profile, then shift types and employees in ID order, compares the planning inputs with the preview, and inserts the new assignments in one transaction. Closing the preview performs no database write. A subsequent preview replaces the session's pending selection.
- An infeasible result reports that the inputs and mandatory rules have no joint solution. If eligible shift choices and fixed assignments prove a staffing shortage, it also shows the first affected date, rule and staffing counts. If fixed rows exceed a monthly cap, the preview exposes the employee and totals. Other infeasible cases can use a separate objective-free CP-SAT diagnostic pass with rule-group assumptions and a one-second solver limit. The general message remains available when this pass yields no labelled conflict. A time-limited solve can return a feasible plan or end without a solution. Team membership insertions and special-day changes remain outside the assignment lock protocol.

## Architectural limitations

- Controller methods combine request handling, domain checks and persistence orchestration.
- Historical assignments reference mutable catalog records. Employee names, shift flags and hours are resolved when read.
- The calendar loads all assignment rows, even though it renders only the selected month and preceding context days.
- Schema startup combines Hibernate updates and one idempotent SQL script. There is no versioned migration history.
- Business dates and layers are stored as strings. Validation and data constraints cover different parts of the invariant.
- The browser contains two left-column preference implementations and two local storage keys. The workbook is built in memory.

See [QA coverage and the isolated Playwright server](TESTING.md#playwright-e2e) and the [technical backlog](TODO.md).
