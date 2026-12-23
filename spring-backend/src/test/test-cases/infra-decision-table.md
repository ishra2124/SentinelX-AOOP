# Infra Decision Table

| Field | Value |
|---|---|
| Project | SentinelX |
| Module | `spring-backend` HTTP API |
| Migration Scope | Migrate the Flask backend to Java Spring Boot while preserving PostgreSQL |
| Integration Test Environment | mock |
| Created At | 2026-12-23 |
| `infra/` Snapshot | infra-missing |
| Status | Draft — table confirmed; baseline coverage remains incomplete |

## Decision Table

| Dependency | Infra Match | Decision | Auth Method | Reason |
|---|---|---|---|---|
| SentinelX PostgreSQL database (`DATABASE_URL`) | No | mock | n/a | The user-confirmed mock mode requires the database dependency to be mocked for baseline verification. |
| Porichoy NID verification API (`api.porichoy.bd`) | No | mock | n/a | The user-confirmed mock mode requires external NID verification requests to be mocked. |
| SMTP email delivery (`SMTP_HOST`) | No | mock | n/a | The user-confirmed mock mode requires email delivery to be captured or simulated rather than sent. |
| Google Gemini assistant API (`generativelanguage.googleapis.com`) | No | mock | n/a | The user-confirmed mock mode requires external assistant requests to be mocked. |
| OpenFoodFacts product API (`world.openfoodfacts.org`) | No | mock | n/a | The user-confirmed mock mode requires external barcode lookup requests to be mocked. |

## Infrastructure Snapshot

The repository has no `infra/` directory; snapshot value is `infra-missing`. The mock mode was confirmed by the user, and the five dependency rows were confirmed individually. No endpoints, credentials, or secrets are recorded in this file.

## Status

The decision table is confirmed. The baseline bundle is not frozen because full entry-point behavior coverage has not been authored or validated.
