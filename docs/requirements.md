# Requirements

> Skeleton. Product requirements are captured feature by feature in later `gss-` PRs.

## Purpose
Onboarding Diary lets new recruits document their onboarding journey, managers follow their recruits, and admins manage users.

## Roles
| Role      | Summary (to be detailed)                              |
| --------- | ----------------------------------------------------- |
| `RECRUIT` | Writes diary entries, tasks, issues and notes.        |
| `MANAGER` | Sees and gives feedback to assigned recruits; reports. |
| `ADMIN`   | Manages users and roles.                               |

## Functional requirements
See [user-stories.md](./user-stories.md) for the MVP stories and [requirements-gaps.md](./requirements-gaps.md) for open questions and chosen defaults.

## Non-functional requirements
- Every API requires login and a role check; only health is public.
- p95 API latency < 500 ms and < 1% errors under 50 concurrent users (see `load/`).
- Backend test coverage ≥ 80%.
- Accessible UI (no serious/critical axe violations) on desktop and mobile.

## Out of scope for bootstrap
Login, user provisioning and all diary features.
