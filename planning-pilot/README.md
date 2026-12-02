# Configurable planning pilot

This Java 21 Maven subproject runs CP-SAT acceptance tests against synthetic inputs. It compiles the same [planner sources](../src/main/java/com/pufi/scheduler/pilot) used by the Scheduler calendar. The acceptance project runs independently of Spring and the database. The application loads the OR-Tools native library when it first solves a team preview.

## Run the acceptance tests

From the Scheduler repository root:

```powershell
.\mvnw.cmd -f planning-pilot/pom.xml test
```

On macOS or Linux, use `./mvnw -f planning-pilot/pom.xml test`. The first run downloads OR-Tools and its platform dependencies. Windows prerequisites are described in the [OR-Tools Maven instructions](https://developers.google.com/optimization/install/java/pkg_windows).

## Combined calendar-profile trial

Run `.\mvnw.cmd -f planning-pilot/pom.xml -Dtest=CombinedPlanningAcceptanceTests test` from the repository root. The test applies the calendar solver's five-second limit to six synthetic workers and a partially fixed 28-day roster. It activates day and night staffing, office minimums and share, standby coverage and hours, monthly and weekly work/rest limits, Sunday rest, shift duration, both workload preferences and the mandatory 24-hour recovery rule. A separate case adds conflicting standby two dates after a fixed shift from the previous month and expects infeasibility.

In the initial verified run, the combined profile produced an optimal result with 81 kept rows and seven additions. The scenario starts with four gaps. The monthly hours objective can add work beyond those gaps within the configured bounds. A standby shift flagged for a staffing period contributes to that general staffing count as well as standby coverage. The trial uses a general night minimum of two and an independent standby night minimum of one, then verifies at least one normal night worker on each date.

## Inputs and profiles

- [Synthetic February 2027](src/test/resources/noc-month.json) supplies synthetic employees, eligible shift types, standby eligibility, local shift times, a fixed vacation, a synthetic holiday overlapping a weekend and work fixed before the month.
- [Strict profile](src/test/resources/noc-strict.json) requires two free Sundays and two calendar rest days after its listed long work and standby types. It uses holiday staffing on an overlapping weekend.
- [Preference profile](src/test/resources/noc-preferred-rest.json) requires one free Sunday, prefers two calendar rest days after the specified standby type and uses weekend staffing on an overlapping holiday.

These are synthetic acceptance profiles. Their values do not prescribe any team's production policy. Change the profile JSON in a fixture or supply a different `RuleProfile` when constructing a `PlanningProblem`. A planning input contains one team's roster and one selected profile. In the application, configure the corresponding team profile and employee eligibility from the management page.

Shift types distinguish local start/end and overnight offset, credited work minutes, standby minutes, location, and the staffing periods to which the type contributes. For example, `x` contributes to both staffing periods. The `xk` sample spans a nominal 24 hours, credits zero work minutes and counts 1,440 standby minutes. Times are resolved in the problem's time zone for interval comparisons.

## Rule boundaries

| Class | Profile settings and behavior |
| --- | --- |
| `StaffingRule` | Required distinct employee counts per roster date and period, plus separate office and standby counts. Standby uses a profile-specific catalog per day type. Missing or zero minimums leave that count unconstrained. A profile resolves weekend/holiday precedence. |
| `ElapsedRestRule` | Minimum actual minutes between timed placements of the selected kinds. |
| `CalendarRestRule` | Number of dates following the triggering roster date, triggering shift codes, and blocked kinds. |
| `SundayRestRule` | Minimum free Sundays, including how vacation and standby count. Work overlapping the Sunday interval counts even if it started on Saturday. |

Elapsed, calendar and Sunday rules can be off, required or preferred. A required rule adds a constraint. A preferred rule adds a weighted penalty to the objective. Weights express trade-offs amongst preferences. The fixed placement, eligibility and non-overlap constraints are always enforced. In this pilot, a fixed vacation or unavailable marker blocks both assignment kinds on its roster date. Candidate times with real overlap are incompatible even across work and standby.

Each solver rule has its own class and receives the common model. To extend the pilot, add validated configuration fields, implement a rule with the constraints or penalty it contributes, register it in `CpSatPlanner`, and add an acceptance case. The solver runs one model with all enabled constraints. Each rule can be tested by changing its profile while keeping the same roster.

## Reading the result

`CpSatPlanner.solve` returns the CP-SAT status, the selected rows for the requested month and the penalty of a found solution. It returns no rows for an infeasible, unknown or invalid result. `FEASIBLE` indicates a usable candidate within the implemented model, while `OPTIMAL` indicates that the configured objective was proven optimal. An `UNKNOWN` result does not prove infeasibility.

The acceptance tests generate with both profiles and check staffing, occupancy, fixed inputs, cross-month context, eligibility, the difference between required and preferred rules, and infeasible cases. Callers must feed the fixed placements on both sides of the month that affect their configured rest rules.

The engine supports a separate monthly standby balance objective weighted by profile. This objective ranks otherwise equally sized proposals by the spread in credited standby minutes among eligible employees.
