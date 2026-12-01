# B2B NOC shift type mapping

This draft records proposed configuration data for the first team. The primary requirements are in `muszakbeosztas_kovetelmenyek.pdf`, sections 2–3 and 5–7. The source workbook is `2027_beosztás_módosítgatások.xlsm`. Its `műszakok` tab supplies the catalog and credited hours, and the monthly `Készenlét óraszám` formulas distinguish 12-hour and 24-hour standby. The recorded values are a team configuration draft. Changes to values or additional shift codes should be possible without changing the engine.

## Initial mapping

The code column preserves the workbook spelling. `Pending` means the value must be confirmed before use in a production solve. Coverage describes staffing periods, independently of credited hours.

| Code | Display name | Kind | Workplace | Credited work (h) | Standby (h) | Staffing coverage |
| --- | --- | --- | --- | ---: | ---: | --- |
| `n` | 12 órás nappali műszak | Work | Office, proposed | 12 | 0 | Day, proposed from the catalog label |
| `é` | 12 órás éjszakai műszak | Work | Office, proposed | 12 | 0 | Night, proposed from the catalog label |
| `x` | 24 órás műszak | Work | Office, proposed | 24 | 0 | Day and night, per PDF |
| `8` | 8 órás nappali műszak | Work | Office, proposed | 8 | 0 | Day, proposed from the catalog label |
| `sz` | Szabadság | Vacation | Not applicable | 8 | 0 | None |
| `nk` | Nappali készenlét | Standby | Pending if applicable | 0 | 12 | Pending |
| `ék` | Éjszakai készenlét | Standby | Pending if applicable | 0 | 12 | Pending |
| `xk` | 24 órás készenlét | Standby | Pending if applicable | 0 | 24 | Pending |
| `nho` | 12 órás nappali műszak távmunkában | Work | Home office | 12 | 0 | Day if HO qualifies for staffing, pending |
| `ého` | 12 órás éjszakai műszak távmunkában | Work | Home office | 12 | 0 | Night if HO qualifies for staffing, pending |
| `xho` | 24 órás műszak távmunkában | Work | Home office | 24 | 0 | Day and night if HO qualifies for staffing, pending |
| `-` | Nincs beosztás | Unavailable marker | Not applicable | 0 | 0 | None |

The workbook's office-use formula supports the proposed office classification for `n`, `é`, `x` and `8`. The `-` entry is a Scheduler marker outside the workbook's eleven-type catalog. A blank cell remains the absence of an assignment. The initial mapping neither generates vacation nor converts a blank into a stored marker.

## Configurable fields

| Owner | Fields |
| --- | --- |
| Shift type | Code, display name, kind, workplace, credited work minutes, standby minutes, local start, local end, end-day offset and staffing periods. |
| Team profile | Permitted shift types, staffing minimums, and which shift types trigger calendar rest, with the number of days and required/preferred status. |
| Employee | Eligible shift types and standby eligibility. No employee permissions are inferred from the catalog. |

The exact start, end and end-day offset are **pending for every timed code**. The workbook documents accounting values and shift labels. It does not establish exact clock times. A 24-hour type represents a return to the same local clock time the following day once its start has been confirmed. Actual elapsed time and credited time remain separate. Vacation and unavailable markers have no timed interval. The example times in the [CP-SAT pilot](planning-pilot/README.md) are synthetic.

## Configuration checks

Use these examples when configuring the first catalog in Scheduler. The workbook is a reference for the sample values.

| Input | Expected mapping or result |
| --- | --- |
| Empty cell and explicit `-` | Keep the distinction between no record and an explicit marker. Neither contributes work or standby hours. |
| `xk` | Credit 0 work hours and 24 standby hours. Staffing coverage and rest behavior come from their respective configuration. |
| `sz` | Credit 8 hours, contribute no staffing, and exclude it from the office/home-office ratio. |
| Timed shift with missing start or end | Report incomplete configuration before attempting to solve. |

The next review should confirm the clock times, HO and standby staffing coverage, and whether standby has a workplace classification. This document contains no imported employee or schedule records.
