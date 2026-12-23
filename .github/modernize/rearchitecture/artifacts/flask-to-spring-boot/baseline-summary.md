# Baseline Summary — Flask to Spring Boot

## Status

**Incomplete; not frozen.** The infrastructure decision table is confirmed, but the behavioral coverage gate has not passed. Do not treat this bundle as migration acceptance coverage.

## Scope decisions

| Module | Decision | Rationale |
|---|---|---|
| Flask backend / Spring Boot HTTP API | In scope | Owns the HTTP routes and directly accesses PostgreSQL and external services. |
| React + TypeScript frontend | Out of scope | It calls the backend API and does not directly access the migrated database or services. |
| Flask SPA/static serving | Not covered | The HTTP operation inventory is limited to explicit API routes; runtime cutover behavior remains unverified. |

## Entry-point inventory

The draft [test-cases.md](../../../../../spring-backend/src/test/test-cases/test-cases.md) inventories 63 explicit HTTP method/path operations: health (1), auth (10), citizen (13), police (13), consumer (10), admin (14), and case messages (2). The explicit-operation inventory does not include Flask implicit `HEAD`/`OPTIONS`, 404/500 handlers, or root/static serving.

Only `GET /api/health` currently has a source-inspected happy-path case. The other 62 operations have no behavioral test case. No operation has a complete happy-path and failure-path pair, so the required coverage gate fails.

## Existing integration tests and conventions

No Flask integration/E2E tests or Java integration/E2E tests were found. Existing Java tests use Maven, JUnit 5, Mockito, and H2 for persistence tests; they are unit/persistence tests and do not provide baseline HTTP coverage.

## Cases and fixtures

| Module | Happy path | Boundary | Special input | Failure | Existing-covered |
|---|---:|---:|---:|---:|---:|
| `spring-backend` HTTP API | 1 | 0 | 0 | 0 | 0 |

Fixture list:

- `testdata/health-response-contract.json`

The health case was checked against `app.py` source only; the Flask service was not launched and no live behavior was captured. The required complete set of 2–5 representative entity records and operation-specific fixtures has not been produced.

## Infrastructure decisions

The user confirmed **mock** mode and confirmed each row in [infra-decision-table.md](../../../../../spring-backend/src/test/test-cases/infra-decision-table.md). PostgreSQL, Porichoy, SMTP, Google Gemini, and OpenFoodFacts are mock dependencies with auth `n/a`. The repository has no `infra/` directory (`infra-missing`).

## Validation

- Entry-point inventory count: 63 explicit API operations.
- Case coverage: 1 happy-path case; no complete failure-path case.
- Required field and data-reference review: the single health case references an existing JSON fixture.
- Overall checklist: **failed** because required happy-path and failure coverage is missing for 62 operations, and the health failure path is unspecified.
- Frozen: **No**. The baseline must be expanded, revalidated, and only then frozen.
- Commit: not created; this partial baseline is not ready to freeze.
