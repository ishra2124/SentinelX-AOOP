# SentinelX

SentinelX is a Bangladesh-focused public safety and consumer-protection platform. It provides role-based portals for citizens, police officers, DNCRP consumer-rights officers, and national administrators.

The application combines public-safety reporting, consumer grievance handling, SOS dispatch, barcode verification, case communication, and the Sentinel Prime civic and legal assistant.

## Main Features

- Citizen registration, NID-oriented verification flow, login, password reset, and session handling
- Five-step crime-report / GD submission with evidence support and case tracking
- Five-step DNCRP consumer-complaint submission with MRP/overcharging validation and reward information
- Emergency SOS beacon with location landmark, police-station routing, status tracking, and stand-down action
- BSTI barcode lookup and consumer-protection guidance
- Police dashboard for reports, assignments, investigation updates, heatmap activity, and emergency dispatch
- DNCRP dashboard for consumer-complaint intake, investigation, enforcement, and reward-status work
- Admin clearance portal for nationwide metrics, AI crime intelligence, audit logs, user provisioning, and CSV export
- Sentinel Prime AI assistant for citizen guidance, case lookups, SOS guidance, and form prefill actions
- admin login shortcut ctrl+alt+A(for confidentiality purpose) or tap 5 times in the logo
## Technology

| Layer | Tools |
|---|---|
| Frontend | React 19, TypeScript, Vite 6, Tailwind CSS 4 |
| Backend | Java 25, Spring Boot 3.5, Maven |
| Database | PostgreSQL for deployment; embedded H2 for local development |
| Authentication | JWT and bcrypt |
| Maps and charts | Leaflet and Recharts |
| UI testing | Optional Selenium notebooks in `Testing/test _ scripts/` |

## Prerequisites

Install the following before running the project:

- Node.js 20 or later
- Java 25 or later
- Apache Maven 3.9 or later
- PostgreSQL only when using the PostgreSQL profile; local development uses H2

Python 3.10 or later, Google Chrome, and the Selenium packages are only needed to run the optional Selenium notebooks. They are not required to run the application.

## Local Setup

Open a PowerShell terminal in the project root (`E:\sentinelX\SentinelX`). In PowerShell, use `npm.cmd` to avoid script execution-policy errors with `npm.ps1`.

### 1. Install frontend dependencies

```powershell
npm.cmd install
```

### 2. Create local environment settings (optional)

Copy `.env.example` to `.env`, then update values only when needed.

```powershell
Copy-Item .env.example .env
```

Minimum local settings:

```env
PORT=5000
FRONTEND_URL=http://localhost:3000
```

By default, Spring Boot uses an embedded H2 database at `spring-backend/sentinelx.mv.db` and seeds demonstration data. No database server is required.

The local profile simulates email delivery when SMTP credentials are not configured and displays the OTP in the app. No email is actually sent in this mode. To send real verification and password-reset emails, configure `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, and `SMTP_PASSWORD` in `.env`.

For PostgreSQL, set both values in `.env`:

```env
SPRING_PROFILES_ACTIVE=postgres
DATABASE_URL=postgresql://USER:PASSWORD@localhost:5432/sentinelx_db
```

## Run the Application

Open two PowerShell terminals in the project root, then start the backend and frontend separately.

### Terminal 1: Spring Boot API

```powershell
npm.cmd run server
```

The API starts at `http://127.0.0.1:5000`.

Health check:

```text
http://127.0.0.1:5000/api/health
```

### Terminal 2: React frontend

```powershell
npm.cmd run dev
```

Open the app at:

```text
http://localhost:3000
```

Vite proxies `/api` requests to the Spring Boot server on port `5000`.
Stop either server with `Ctrl+C` in its terminal.

## Demo Accounts

The local database seeds the following accounts. The default password is `demo1234`.

| Role | Login identifier | Password |
|---|---|---|
| Citizen | `citizen.tanvir@example.com` | `demo1234` |
| Police | `police.kamrul@dmp.gov.bd` | `demo1234` |
| Consumer Rights / DNCRP | `shamim.reza@dncrp.gov.bd` | `demo1234` |
| Administrator | `admin@sentinelx.gov.bd` | `demo1234` |

### Administrator access

Administrators cannot use the public **Sign In** form. Open the dedicated clearance portal:

```text
http://localhost:3000/#/admin-clearance
```

Use the clearance key from `.env` (`ADMIN_CLEARANCE_KEY`). The demonstration default is:

```text
HQ-BANGLADESH-SECURITY-2026
```

For any deployed environment, replace all default secrets and demo credentials.

## Environment Variables

`.env.example` lists all supported variables. The common options are:

| Variable | Purpose |
|---|---|
| `DATABASE_URL` | PostgreSQL connection string; unset for local H2 development |
| `SPRING_PROFILES_ACTIVE` | Set to `postgres` when using PostgreSQL; local H2 is the default |
| `PORT` | Spring Boot server port; default `5000` |
| `FRONTEND_URL` | Frontend address used by backend-generated links |
| `JWT_SECRET` | JWT signing secret |
| `ADMIN_CLEARANCE_KEY` | Required for the administrator clearance portal |
| `GEMINI_API_KEY` | Optional Gemini key for AI-assistant integration |
| `GEMINI_API_KEY_BACKUP` | Optional backup Gemini key |
| `SMTP_*` | Optional SMTP settings for real email delivery |

Do not commit a real `.env` file containing production credentials.

## Useful Commands

```powershell
# Start frontend development server
npm.cmd run dev

# Start Spring Boot backend
npm.cmd run server

# Type-check the frontend
npm.cmd run lint

# Build the production frontend into dist/
npm.cmd run build
```

## Production-Style Local Run

Build the frontend first:

```powershell
npm.cmd run build
npm.cmd run server
```

Spring Boot serves the API. Deploy the generated `dist/` frontend separately with a static web server.

## Selenium Testing

The Selenium notebooks are in `Testing/test _ scripts/`:

```text
TC_01_Landing_Page_Load.ipynb
TC_02_Citizen_Login.ipynb
TC_03_Invalid_Login.ipynb
TC_04_Citizen_Registration.ipynb
TC_05_Crime_Report_Submission.ipynb
TC_06_Consumer_Complaint.ipynb
TC_07_Barcode_Verification.ipynb
TC_08_SOS_Emergency_Beacon.ipynb
TC_09_Admin_Export_Crime_Stats.ipynb
TC_10_SentiBot_Widget.ipynb
```

### Run Selenium tests

1. Start the Spring Boot backend and Vite frontend using the commands above.
2. Install the testing tools:

   ```bash
   python -m pip install selenium webdriver-manager notebook
   ```

3. Start Jupyter Notebook:

   ```bash
   jupyter notebook
   ```

4. Open a notebook from `Testing/test _ scripts/` and run its cell.

`TC_09_Admin_Export_Crime_Stats.ipynb` downloads generated CSV evidence into `Testing/test _ scripts/downloads/`.

Manual test sheets and the bug/feedback report are available in `Testing/`.

## Project Structure

```text
spring-backend/            Spring Boot API, persistence, services, and tests
src/                       React application and dashboards
Testing/                   Selenium notebooks and test evidence
public/                    Public frontend assets
```

## Main API Groups

| Area | Base path |
|---|---|
| Health | `/api/health` |
| Authentication | `/api/auth` |
| Citizen services | `/api/citizen` |
| Police operations | `/api/police` |
| Consumer-rights operations | `/api/consumer` |
| Administration | `/api/admin` |
| Case messages | `/api/cases` |

## Notes

- This is an academic/demo project. Do not use demo data, default passwords, or development security settings for real emergency reporting.
- An SOS test creates or updates an emergency record. Re-run it only in the local test environment and use the stand-down control after testing.
