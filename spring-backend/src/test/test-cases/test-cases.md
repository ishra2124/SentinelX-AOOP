# Pre-Migration Behavioral Baseline (Draft)

## Metadata

| Field | Value |
|---|---|
| Project | SentinelX |
| Module | `spring-backend` HTTP API |
| Migration Scope | Migrate the Flask backend to Java Spring Boot while preserving PostgreSQL and existing behavior |
| Created At | 2026-12-23 |
| Status | Draft — incomplete and not frozen |
| Testing Conventions | Maven, JUnit 5, Mockito; existing tests are unit/persistence tests, with no integration/E2E baseline tests found |

### Scope and evidence

- Behavior source: the original Flask implementation; React/TypeScript is a thin caller and does not directly access the migrated database.
- The target test source root is `spring-backend/src/test/`.
- The baseline integration-test mode is mock. Decisions are recorded in [infra-decision-table.md](infra-decision-table.md).
- No baseline test code is generated in this phase.

## Test Cases

### TC-WEB-001 — Health endpoint returns service metadata

| Field | Value |
|---|---|
| ID | TC-WEB-001 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/health` |
| Description | The health endpoint returns the API status, platform, jurisdiction, database engine, connection flag, and UTC timestamp. |

**Trigger**

Send `GET /api/health` with no body and no authentication header.

**Preconditions**

- Flask API process is running and completed database initialization.

**Expected Response**

HTTP `200`, JSON body matching `testdata/health-response-contract.json`; `databaseEngine` is the configured engine name and `timestamp` is a UTC ISO-8601 datetime.

**Resource Verification**

- `none` — the route handler performs no database query or mutation.

**Data References**

- `testdata/health-response-contract.json`

**Source Reference**

- `app.py`, `health()`.

## Declared Flask API operation inventory

This inventory records every explicit API method/path found in the Flask route decorators and the health route. It is an inventory, **not** a claim that each operation has a complete behavioral case. Unless otherwise noted, the case status is **not covered**: no complete happy-path and failure-path contract has been specified for that operation.

| ID | Method | Path | Flask source reference | Behavioral case status |
|---|---|---|---|---|
| API-001 | GET | `/api/health` | `app.py:22` | Happy path: BASE-HEALTH-001; failure path not specified |
| API-002 | POST | `/api/auth/verify-nid` | `backend/routes/auth_routes.py:48` | Not covered |
| API-003 | POST | `/api/auth/send-email-otp` | `backend/routes/auth_routes.py:83` | Not covered |
| API-004 | POST | `/api/auth/verify-email-otp` | `backend/routes/auth_routes.py:122` | Not covered |
| API-005 | POST | `/api/auth/register` | `backend/routes/auth_routes.py:159` | Not covered |
| API-006 | POST | `/api/auth/login` | `backend/routes/auth_routes.py:235` | Not covered |
| API-007 | POST | `/api/auth/admin-clearance` | `backend/routes/auth_routes.py:335` | Not covered |
| API-008 | GET | `/api/auth/me` | `backend/routes/auth_routes.py:426` | Not covered |
| API-009 | POST | `/api/auth/change-password` | `backend/routes/auth_routes.py:435` | Not covered |
| API-010 | POST | `/api/auth/forgot-password/request-otp` | `backend/routes/auth_routes.py:487` | Not covered |
| API-011 | POST | `/api/auth/forgot-password/reset` | `backend/routes/auth_routes.py:529` | Not covered |
| API-012 | POST | `/api/citizen/reports` | `backend/routes/citizen_routes.py:32` | Not covered |
| API-013 | GET | `/api/citizen/reports` | `backend/routes/citizen_routes.py:154` | Not covered |
| API-014 | POST | `/api/citizen/complaints` | `backend/routes/citizen_routes.py:170` | Not covered |
| API-015 | GET | `/api/citizen/complaints` | `backend/routes/citizen_routes.py:275` | Not covered |
| API-016 | POST | `/api/citizen/sos` | `backend/routes/citizen_routes.py:291` | Not covered |
| API-017 | GET | `/api/citizen/sos/active` | `backend/routes/citizen_routes.py:406` | Not covered |
| API-018 | POST | `/api/citizen/sos/resolve` | `backend/routes/citizen_routes.py:421` | Not covered |
| API-019 | GET | `/api/citizen/emergency-alerts` | `backend/routes/citizen_routes.py:464` | Not covered |
| API-020 | GET | `/api/citizen/notifications` | `backend/routes/citizen_routes.py:480` | Not covered |
| API-021 | POST | `/api/citizen/notifications/<notif_id>/read` | `backend/routes/citizen_routes.py:490` | Not covered |
| API-022 | GET | `/api/citizen/consumer/rewards/<complaint_id>/e-check.pdf` | `backend/routes/citizen_routes.py:496` | Not covered |
| API-023 | GET | `/api/citizen/barcode/<barcode>` | `backend/routes/citizen_routes.py:663` | Not covered |
| API-024 | POST | `/api/citizen/assistant` | `backend/routes/citizen_routes.py:779` | Not covered |
| API-025 | GET | `/api/police/dashboard-summary` | `backend/routes/police_routes.py:43` | Not covered |
| API-026 | GET | `/api/police/reports` | `backend/routes/police_routes.py:121` | Not covered |
| API-027 | POST | `/api/police/reports/<report_id>/verify` | `backend/routes/police_routes.py:215` | Not covered |
| API-028 | POST | `/api/police/reports/<report_id>/status` | `backend/routes/police_routes.py:282` | Not covered |
| API-029 | POST | `/api/police/reports/<report_id>/assign` | `backend/routes/police_routes.py:371` | Not covered |
| API-030 | GET | `/api/police/officers` | `backend/routes/police_routes.py:481` | Not covered |
| API-031 | GET | `/api/police/heatmap` | `backend/routes/police_routes.py:533` | Not covered |
| API-032 | POST | `/api/police/heatmap/action` | `backend/routes/police_routes.py:645` | Not covered |
| API-033 | GET | `/api/police/emergency-alerts` | `backend/routes/police_routes.py:718` | Not covered |
| API-034 | POST | `/api/police/emergency-alerts` | `backend/routes/police_routes.py:727` | Not covered |
| API-035 | POST | `/api/police/emergency-alerts/<alert_id>/toggle-active` | `backend/routes/police_routes.py:799` | Not covered |
| API-036 | GET | `/api/police/sos` | `backend/routes/police_routes.py:829` | Not covered |
| API-037 | POST | `/api/police/sos/<sos_id>/respond` | `backend/routes/police_routes.py:859` | Not covered |
| API-038 | GET | `/api/consumer/dashboard-summary` | `backend/routes/consumer_routes.py:53` | Not covered |
| API-039 | GET | `/api/consumer/complaints` | `backend/routes/consumer_routes.py:176` | Not covered |
| API-040 | POST | `/api/consumer/complaints/<complaint_id>/claim` | `backend/routes/consumer_routes.py:271` | Not covered |
| API-041 | POST | `/api/consumer/complaints/<complaint_id>/status` | `backend/routes/consumer_routes.py:350` | Not covered |
| API-042 | POST | `/api/consumer/complaints/<complaint_id>/reward-status` | `backend/routes/consumer_routes.py:657` | Not covered |
| API-043 | GET | `/api/consumer/officers` | `backend/routes/consumer_routes.py:697` | Not covered |
| API-044 | GET | `/api/consumer/shops` | `backend/routes/consumer_routes.py:718` | Not covered |
| API-045 | POST | `/api/consumer/shops` | `backend/routes/consumer_routes.py:736` | Not covered |
| API-046 | GET | `/api/consumer/barcodes` | `backend/routes/consumer_routes.py:791` | Not covered |
| API-047 | POST | `/api/consumer/barcodes` | `backend/routes/consumer_routes.py:800` | Not covered |
| API-048 | GET | `/api/admin/system-overview` | `backend/routes/admin_routes.py:37` | Not covered |
| API-049 | GET | `/api/admin/users` | `backend/routes/admin_routes.py:82` | Not covered |
| API-050 | DELETE | `/api/admin/users/<user_id>` | `backend/routes/admin_routes.py:91` | Not covered |
| API-051 | PATCH | `/api/admin/users/<user_id>/assigned-district` | `backend/routes/admin_routes.py:162` | Not covered |
| API-052 | POST | `/api/admin/users` | `backend/routes/admin_routes.py:190` | Not covered |
| API-053 | GET | `/api/admin/ai-predictions` | `backend/routes/admin_routes.py:294` | Not covered |
| API-054 | POST | `/api/admin/ai-predictions/generate` | `backend/routes/admin_routes.py:316` | Not covered |
| API-055 | POST | `/api/admin/ai-predictions/directives` | `backend/routes/admin_routes.py:356` | Not covered |
| API-056 | POST | `/api/admin/ai-predictions/fast-track-sos-directive` | `backend/routes/admin_routes.py:371` | Not covered |
| API-057 | GET | `/api/admin/ai-predictions/directives` | `backend/routes/admin_routes.py:414` | Not covered |
| API-058 | GET | `/api/admin/reports` | `backend/routes/admin_routes.py:424` | Not covered |
| API-059 | POST | `/api/admin/audit-logs/log-export` | `backend/routes/admin_routes.py:434` | Not covered |
| API-060 | GET | `/api/admin/audit-logs` | `backend/routes/admin_routes.py:451` | Not covered |
| API-061 | GET | `/api/admin/security-config` | `backend/routes/admin_routes.py:465` | Not covered |
| API-062 | GET | `/api/cases/<case_id>/messages` | `backend/routes/case_message_routes.py:96` | Not covered |
| API-063 | POST | `/api/cases/<case_id>/messages` | `backend/routes/case_message_routes.py:96` | Not covered |

## Explicitly incomplete coverage

- One of 63 declared API method/path operations has a behavioral case (1/63); 62 are inventory-only.
- No operation has a complete, verified happy-path plus failure-path pair. The health case has only a happy path.
- No database-backed API state transitions, authentication/authorization matrix, error-body matrix, PDF behavior, or external-service fallback behavior has been frozen.
- The source statically declares additional Flask behavior not represented as API operations here: automatic `HEAD`/`OPTIONS`, API 404/500 handlers, and root/SPA/static serving. These remain outside the declared API inventory and are not behaviorally specified.
- The inventory was statically collected from the frozen source snapshot; no Flask service was run and no live behavior was observed.
- This bundle is therefore a partial baseline and must not be treated as complete migration acceptance coverage.
