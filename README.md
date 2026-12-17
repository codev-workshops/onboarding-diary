# onboarding-diary
Onboarding Diary Application - A web application for new recruits to document their onboarding journey.

Recruits log tasks, issues, feedback and notes; Managers review their assigned recruits and download reports; Admins manage users.
Full specification: [`docs/SPECIFICATION.md`](docs/SPECIFICATION.md). UI follows [`devin_context/design-system`](devin_context/design-system).

| Part | Stack |
|---|---|
| `backend/` | ASP.NET Core Web API (.NET 10), EF Core + SQLite, JWT, QuestPDF |
| `frontend/` | React 19 + TypeScript + Vite + Tailwind CSS v4 |

## Prerequisites
- .NET SDK 10
- Node.js 22+

## Run locally
```bash
# API on http://localhost:5207 (creates onboarding.db on first start)
cd backend/OnboardingDiary.Api && dotnet run --launch-profile http

# UI on http://localhost:5173 (proxies /api to the API; override with API_URL)
cd frontend && npm install && npm run dev
```

**The first account to sign up becomes Admin.** Every later sign-up is a Recruit. Admins promote Managers, assign recruits to managers and deactivate users on the **Users** page. On a fresh deployment, sign up immediately so nobody else claims the Admin account (the API logs a warning while there are no users).

Optional demo data (Development only, empty database): set `Seed__Demo=true` to create `admin@demo.local`, `manager@demo.local` and `recruit@demo.local` (password `Passw0rd!`).

## Configuration
| Setting | Default | Notes |
|---|---|---|
| `ConnectionStrings__Default` | `Data Source=onboarding.db` | SQLite file |
| `Jwt__Key` | random in Development | **Required** (≥32 chars) in other environments; never commit it |
| `Jwt__ExpiryHours` | `8` | |
| `RateLimiting__AuthPerMinute` | `10` | Per-IP limit on login/register |

## Roles
| | Recruit | Manager | Admin |
|---|---|---|---|
| Own diary (tasks, issues, feedback, notes) | create / edit / delete | — | — |
| View diaries & notes | own | assigned recruits (read-only) | all (read-only) |
| Reports (PDF/CSV) | own | assigned recruits | all |
| Manage users | — | — | ✓ |

## Test, lint, build
```bash
dotnet test backend
cd frontend && npm run lint && npm test && npm run build
```
