#!/usr/bin/env python3
"""
Idempotent demo-environment seed script for Onboarding Diary (V3).

Creates sample departments, an additional Admin, Managers, Recruits (plus a pending
signup), AUTO & MANUAL onboarding checklists, tasks (completed, in-progress, overdue
& blocked, draft), time entries, linked issues (open high, open critical, resolved),
feedback (positive, concern, suggestion, draft), additional notes (shared & private),
tags, and comments via the REST API.

Usage:
    python3 scripts/seed-demo-data.py
    python3 scripts/seed-demo-data.py --api http://localhost:8080/api \
        --admin-email admin@onboardingdiary.local --admin-password Admin123! \
        --demo-password DemoPass1!
"""

import argparse
from datetime import date, timedelta
import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request


def _is_loopback_url(url: str) -> bool:
    host = (urllib.parse.urlparse(url).hostname or "").lower()
    return host in ("localhost", "127.0.0.1", "::1")


class ApiClient:
    def __init__(self, base_url: str):
        self.base_url = base_url.rstrip("/")

    def request(self, method: str, path: str, data=None, token: str | None = None):
        headers = {"Content-Type": "application/json"}
        if token:
            headers["Authorization"] = f"Bearer {token}"
        body = json.dumps(data).encode("utf-8") if data is not None else None
        req = urllib.request.Request(
            f"{self.base_url}{path}", data=body, headers=headers, method=method
        )
        try:
            with urllib.request.urlopen(req) as resp:
                raw = resp.read().decode("utf-8")
                return resp.status, (json.loads(raw) if raw else None)
        except urllib.error.HTTPError as err:
            raw = err.read().decode("utf-8")
            raise RuntimeError(f"{method} {path} -> {err.code}: {raw}") from err

    def login(self, email: str, password: str) -> str:
        _, data = self.request("POST", "/auth/login", {"email": email, "password": password})
        if "token" not in data:
            status = data.get("status", "UNKNOWN")
            raise RuntimeError(
                f"Login for {email} did not return a session token (status={status}). "
                "Demo seeding requires accounts without interactive 2FA challenges."
            )
        return data["token"]


def ensure_department(api: ApiClient, admin_tok: str, code: str, name: str) -> dict:
    _, depts = api.request("GET", "/departments", token=admin_tok)
    for d in depts:
        if d["code"] == code:
            return d
    _, created = api.request(
        "POST", "/admin/departments", {"code": code, "name": name}, token=admin_tok
    )
    return created


def find_user(api: ApiClient, admin_tok: str, email: str) -> dict | None:
    _, page = api.request(
        "GET", f"/admin/users?q={urllib.parse.quote(email)}", token=admin_tok
    )
    for u in page["content"]:
        if u["email"].lower() == email.lower():
            return u
    return None


def ensure_user(
    api: ApiClient,
    admin_tok: str,
    name: str,
    email: str,
    password: str,
    role: str | None = None,
    department_id: str | None = None,
    manager_id: str | None = None,
) -> dict:
    user = find_user(api, admin_tok, email)
    created = False
    if user is None:
        api.request("POST", "/auth/signup", {"name": name, "email": email, "password": password})
        user = find_user(api, admin_tok, email)
        if user is None:
            raise RuntimeError(f"Failed to locate newly signed-up user {email}")
        created = True
    if role and user.get("accountStatus") == "EMAIL_VERIFICATION":
        raise RuntimeError(
            f"Demo account {email} is awaiting email verification. "
            "Demo seeding requires an environment with email verification disabled."
        )
    if role and user["role"] == "PENDING":
        if not created:
            raise RuntimeError(
                f"Refusing to promote pre-existing PENDING account {email} to {role}; "
                "remove or review the existing signup first."
            )
        payload = {"role": role, "version": user["version"]}
        if department_id:
            payload["departmentId"] = department_id
        if manager_id:
            payload["managerId"] = manager_id
        _, user = api.request("PATCH", f"/admin/users/{user['id']}", payload, token=admin_tok)
    return user


def ensure_checklist(api: ApiClient, admin_tok: str, payload: dict) -> dict:
    _, existing = api.request("GET", "/checklists", token=admin_tok)
    for cl in existing:
        if cl["name"] == payload["name"] and cl["departmentId"] == payload["departmentId"]:
            return cl
    _, created = api.request("POST", "/checklists", payload, token=admin_tok)
    return created


def ensure_task(api: ApiClient, token: str, title: str, payload: dict) -> dict:
    _, page = api.request(
        "GET", f"/tasks?size=50&q={urllib.parse.quote(title)}", token=token
    )
    for t in page["content"]:
        if t["title"] == title:
            return t
    _, created = api.request("POST", "/tasks", payload, token=token)
    return created


def ensure_issue(api: ApiClient, token: str, title: str, payload: dict) -> dict:
    _, page = api.request(
        "GET", f"/issues?size=50&q={urllib.parse.quote(title)}", token=token
    )
    for i in page["content"]:
        if i["title"] == title:
            return i
    _, created = api.request("POST", "/issues", payload, token=token)
    return created


def ensure_feedback(api: ApiClient, token: str, subject: str, payload: dict) -> dict:
    _, page = api.request(
        "GET", f"/feedback?size=50&q={urllib.parse.quote(subject)}", token=token
    )
    for fb in page["content"]:
        if fb["subject"] == subject:
            return fb
    _, created = api.request("POST", "/feedback", payload, token=token)
    return created


def ensure_note(api: ApiClient, token: str, title: str, payload: dict) -> dict:
    _, page = api.request(
        "GET", f"/notes?size=50&q={urllib.parse.quote(title)}", token=token
    )
    for n in page["content"]:
        if n["title"] == title:
            return n
    _, created = api.request("POST", "/notes", payload, token=token)
    return created


def ensure_resolved_issue(
    api: ApiClient, token: str, title: str, payload: dict, resolution_notes: str
) -> dict:
    issue = ensure_issue(api, token, title, payload)
    if issue["status"] == "DRAFT":
        _, issue = api.request(
            "PATCH", f"/issues/{issue['id']}", {"status": "OPEN", "version": issue["version"]}, token=token
        )
    if issue["status"] == "OPEN":
        _, issue = api.request(
            "PATCH", f"/issues/{issue['id']}", {"status": "IN_PROGRESS", "version": issue["version"]}, token=token
        )
    if issue["status"] == "IN_PROGRESS":
        _, issue = api.request(
            "PATCH",
            f"/issues/{issue['id']}",
            {"status": "RESOLVED", "resolutionNotes": resolution_notes, "version": issue["version"]},
            token=token,
        )
    return issue


def ensure_issue_status(api: ApiClient, token: str, title: str, payload: dict, target_status: str) -> dict:
    issue = ensure_issue(api, token, title, payload)
    if target_status == "DRAFT":
        return issue
    if issue["status"] == "DRAFT":
        _, issue = api.request(
            "PATCH", f"/issues/{issue['id']}", {"status": "OPEN", "version": issue["version"]}, token=token
        )
    if target_status == "IN_PROGRESS" and issue["status"] == "OPEN":
        _, issue = api.request(
            "PATCH", f"/issues/{issue['id']}", {"status": "IN_PROGRESS", "version": issue["version"]}, token=token
        )
    return issue


def ensure_task_status(
    api: ApiClient, token: str, title: str, payload: dict, target_status: str, blocker_issue: dict | None = None
) -> dict:
    task = ensure_task(api, token, title, payload)
    if target_status == "DRAFT":
        return task
    if task["status"] == "DRAFT":
        _, task = api.request(
            "PATCH", f"/tasks/{task['id']}", {"status": "TODO", "version": task["version"]}, token=token
        )
    if target_status == "TODO":
        return task
    if target_status == "BLOCKED":
        if (
            task["status"] in ("TODO", "IN_PROGRESS")
            and blocker_issue
            and blocker_issue.get("status") in ("OPEN", "IN_PROGRESS")
        ):
            api.request(
                "POST",
                f"/tasks/{task['id']}/links",
                {"issueId": blocker_issue["id"], "version": task["version"]},
                token=token,
            )
            _, task = api.request("GET", f"/tasks/{task['id']}", token=token)
            _, task = api.request(
                "PATCH", f"/tasks/{task['id']}", {"status": "BLOCKED", "version": task["version"]}, token=token
            )
        return task
    if task["status"] == "TODO":
        _, task = api.request(
            "PATCH", f"/tasks/{task['id']}", {"status": "IN_PROGRESS", "version": task["version"]}, token=token
        )
    if target_status == "COMPLETED" and task["status"] == "IN_PROGRESS":
        _, task = api.request(
            "PATCH", f"/tasks/{task['id']}", {"status": "COMPLETED", "version": task["version"]}, token=token
        )
    return task


def ensure_full_coverage(api: ApiClient, token: str, name: str, category_id: str, today: date) -> None:
    """Guarantee every recruit has records in every status, priority, severity, and feedback type."""
    td = str(today)

    # Issues across all statuses (DRAFT, OPEN, IN_PROGRESS, RESOLVED) and all severities (LOW, MEDIUM, HIGH, CRITICAL)
    ensure_issue_status(api, token, f"{name}: Draft Environment Note", {
        "entryDate": td,
        "title": f"{name}: Draft Environment Note",
        "description": "Draft issue capturing minor setup question before publishing.",
        "severity": "LOW",
        "tags": ["setup", "draft"],
    }, "DRAFT")

    open_issues: dict[str, dict] = {}
    for sev, summary, days_ago in [
        ("CRITICAL", "Production Read-Only Access Missing", 2),
        ("HIGH", "CI Runner Credentials Expired", 2),
        ("MEDIUM", "Staging Test Dataset Out of Sync", 3),
        ("LOW", "Local Docs Hot-Reload Warning", 1),
    ]:
        open_issues[sev] = ensure_issue_status(api, token, f"{name}: {summary}", {
            "entryDate": str(today - timedelta(days=days_ago)),
            "title": f"{name}: {summary}",
            "description": f"{sev.title()}-severity onboarding issue tracked for {name}.",
            "severity": sev,
            "tags": ["onboarding", sev.lower()],
        }, "OPEN")

    ensure_issue_status(api, token, f"{name}: Investigating Webhook Retry Delay", {
        "entryDate": str(today - timedelta(days=2)),
        "title": f"{name}: Investigating Webhook Retry Delay",
        "description": "Actively pairing with team lead to trace retry timings in staging.",
        "severity": "HIGH",
        "tags": ["investigation", "staging"],
    }, "IN_PROGRESS")

    ensure_resolved_issue(
        api,
        token,
        f"{name}: Initial SSO Group Sync Delay",
        {
            "entryDate": str(today - timedelta(days=3)),
            "title": f"{name}: Initial SSO Group Sync Delay",
            "description": "Default team permissions took an extra sync cycle on day 1.",
            "severity": "MEDIUM",
            "tags": ["sso", "access"],
        },
        "Verified SSO group membership refreshed and access works cleanly.",
    )

    # Tasks across all statuses (DRAFT, TODO, IN_PROGRESS, BLOCKED, COMPLETED) and all priorities (LOW, MEDIUM, HIGH)
    ensure_task_status(api, token, f"{name}: Draft Learning Goals", {
        "entryDate": td,
        "title": f"{name}: Draft Learning Goals",
        "description": "Outline 30-60-90 day learning goals before publishing.",
        "categoryId": category_id,
        "priority": "LOW",
        "tags": ["goals", "onboarding"],
    }, "DRAFT")

    ensure_task_status(api, token, f"{name}: Review Team Runbooks", {
        "entryDate": str(today - timedelta(days=1)),
        "title": f"{name}: Review Team Runbooks",
        "description": "Read incident response and on-call escalation guides.",
        "categoryId": category_id,
        "priority": "LOW",
        "dueDate": str(today + timedelta(days=4)),
        "estimateHours": 1.0,
        "tags": ["docs", "runbooks"],
    }, "TODO")

    ensure_task_status(api, token, f"{name}: Complete Domain Walkthrough", {
        "entryDate": str(today - timedelta(days=4)),
        "title": f"{name}: Complete Domain Walkthrough",
        "description": "Walk through core workflows and update onboarding checklist notes.",
        "categoryId": category_id,
        "priority": "MEDIUM",
        "dueDate": str(today - timedelta(days=1)),
        "estimateHours": 2.0,
        "tags": ["domain", "week-1"],
    }, "IN_PROGRESS")

    for prio, issue_sev, title in [
        ("HIGH", "HIGH", "Verify Automated Pipeline Deployment"),
        ("MEDIUM", "MEDIUM", "Validate Staging Seed Fixtures"),
        ("LOW", "LOW", "Clean Up Local Dev Warning"),
    ]:
        ensure_task_status(
            api,
            token,
            f"{name}: {title}",
            {
                "entryDate": str(today - timedelta(days=3)),
                "title": f"{name}: {title}",
                "description": f"{prio.title()}-priority task currently blocked by an open {issue_sev.lower()} issue.",
                "categoryId": category_id,
                "priority": prio,
                "dueDate": str(today - timedelta(days=2)),
                "estimateHours": 1.5,
                "tags": ["blocker", prio.lower()],
            },
            "BLOCKED",
            blocker_issue=open_issues[issue_sev],
        )

    done_task = ensure_task_status(api, token, f"{name}: Complete Security Awareness Module", {
        "entryDate": str(today - timedelta(days=5)),
        "title": f"{name}: Complete Security Awareness Module",
        "description": "Finished mandatory security & privacy onboarding training.",
        "categoryId": category_id,
        "priority": "HIGH",
        "estimateHours": 1.0,
        "tags": ["security", "compliance"],
    }, "IN_PROGRESS")
    if done_task["status"] != "COMPLETED":
        _, entries = api.request("GET", f"/tasks/{done_task['id']}/time-entries", token=token)
        if not entries:
            api.request("POST", f"/tasks/{done_task['id']}/time-entries", {
                "entryDate": str(today - timedelta(days=2)), "minutes": 60, "note": "Completed security module"
            }, token=token)
        api.request("PATCH", f"/tasks/{done_task['id']}", {"status": "COMPLETED", "version": done_task["version"]}, token=token)

    # Feedback across all 3 types (POSITIVE, SUGGESTION, CONCERN)
    for fb_type, subject, details in [
        ("POSITIVE", f"{name}: Smooth Buddy Pairing", "Daily check-ins and clear docs made the first week productive."),
        ("SUGGESTION", f"{name}: Add Quick-Start Architecture Diagram", "A single-page service map in the wiki would help new hires ramp faster."),
        ("CONCERN", f"{name}: Provisioning Lead Time", "Waiting on staging access delayed hands-on testing by a day."),
    ]:
        fb = ensure_feedback(api, token, subject, {
            "entryDate": td,
            "subject": subject,
            "details": details,
            "type": fb_type,
        })
        if fb["status"] == "DRAFT":
            api.request("PATCH", f"/feedback/{fb['id']}", {"status": "SUBMITTED", "version": fb["version"]}, token=token)

    # Private + shared note
    ensure_note(api, token, f"{name}: Personal 1:1 Prep (Private)", {
        "entryDate": td,
        "title": f"{name}: Personal 1:1 Prep (Private)",
        "content": "Private reflection notes for upcoming manager sync.",
        "tags": ["1-on-1", "private"],
    })
    shared_note = ensure_note(api, token, f"{name}: Onboarding Highlights", {
        "entryDate": td,
        "title": f"{name}: Onboarding Highlights",
        "content": "Summary of key learnings and helpful references from week 1.",
        "tags": ["onboarding", "summary"],
    })
    if shared_note["status"] == "PRIVATE":
        api.request("POST", f"/notes/{shared_note['id']}/share", {"version": shared_note["version"]}, token=token)


def seed(api_url: str, admin_email: str, admin_password: str, demo_password: str, demo_domain: str):
    api = ApiClient(api_url)
    admin_tok = api.login(admin_email, admin_password)

    priya_email = f"priya.admin@{demo_domain}"
    maya_email = f"maya.manager@{demo_domain}"
    liam_email = f"liam.manager@{demo_domain}"
    alex_email = f"alex.recruit@{demo_domain}"
    samira_email = f"samira.recruit@{demo_domain}"
    noah_email = f"noah.recruit@{demo_domain}"
    jordan_email = f"jordan.pending@{demo_domain}"

    # 1. Departments
    eng = ensure_department(api, admin_tok, "ENGINEERING", "Engineering")
    prod = ensure_department(api, admin_tok, "PRODUCT", "Product")
    ensure_department(api, admin_tok, "DESIGN", "Design")
    ensure_department(api, admin_tok, "DATA_SCIENCE", "Data Science")

    def active_categories(dept_id: str) -> list[dict]:
        _, cats = api.request("GET", f"/task-categories?department_id={dept_id}", token=admin_tok)
        return [c for c in cats if c.get("active", True)]

    eng_cats = active_categories(eng["id"])
    prod_cats = active_categories(prod["id"])

    # 2. Additional Admin & Managers
    ensure_user(api, admin_tok, "Priya Nair (Admin)", priya_email, demo_password, role="ADMIN")
    maya = ensure_user(
        api, admin_tok, "Maya Chen (Eng Manager)", maya_email,
        demo_password, role="MANAGER", department_id=eng["id"]
    )
    liam = ensure_user(
        api, admin_tok, "Liam Patel (Product Manager)", liam_email,
        demo_password, role="MANAGER", department_id=prod["id"]
    )

    # 3. Onboarding Checklists (AUTO + MANUAL)
    ensure_checklist(api, admin_tok, {
        "name": "Engineering First Week",
        "description": "Core dev setup, architecture walkthrough, and first PR.",
        "departmentId": eng["id"],
        "creationMode": "AUTO",
        "enabled": True,
        "items": [
            {
                "title": "Set up local JDK 17, Node 20 & IDE",
                "description": "Clone repo and run backend + frontend locally.",
                "categoryId": eng_cats[0]["id"],
                "priority": "HIGH",
                "estimateHours": 2.0,
                "dueInDays": 2,
                "sortOrder": 0,
            },
            {
                "title": "Read Architecture & Security Guidelines",
                "description": "Review ARCHITECTURE.md and auth/RBAC rules.",
                "categoryId": eng_cats[min(1, len(eng_cats) - 1)]["id"],
                "priority": "MEDIUM",
                "estimateHours": 1.5,
                "dueInDays": 4,
                "sortOrder": 1,
            },
            {
                "title": "Ship First Bugfix PR",
                "description": "Pick a starter ticket, open PR, and address review feedback.",
                "categoryId": eng_cats[0]["id"],
                "priority": "HIGH",
                "estimateHours": 4.0,
                "dueInDays": 7,
                "sortOrder": 2,
            },
        ],
    })

    eng_manual_cl = ensure_checklist(api, admin_tok, {
        "name": "Production On-Call Readiness",
        "description": "Manual checklist triggered when recruit is ready for shadow rotation.",
        "departmentId": eng["id"],
        "creationMode": "MANUAL",
        "enabled": True,
        "items": [
            {
                "title": "Complete Runbook & Alerting Walkthrough",
                "description": "Review OPERATIONS.md and SMTP health alerts.",
                "categoryId": eng_cats[0]["id"],
                "priority": "HIGH",
                "estimateHours": 2.0,
                "dueInDays": 5,
                "sortOrder": 0,
            },
            {
                "title": "Shadow Primary On-Call Engineer",
                "description": "Pair on triage and incident handoff.",
                "categoryId": eng_cats[min(1, len(eng_cats) - 1)]["id"],
                "priority": "MEDIUM",
                "estimateHours": 3.0,
                "dueInDays": 10,
                "sortOrder": 1,
            },
        ],
    })

    ensure_checklist(api, admin_tok, {
        "name": "Product Onboarding Essentials",
        "description": "Customer interviews, roadmap review, and analytics overview.",
        "departmentId": prod["id"],
        "creationMode": "AUTO",
        "enabled": True,
        "items": [
            {
                "title": "Review Q1-Q4 Product Roadmap",
                "description": "Understand V1-V3 milestones and KPIs.",
                "categoryId": prod_cats[0]["id"],
                "priority": "HIGH",
                "estimateHours": 2.0,
                "dueInDays": 3,
                "sortOrder": 0,
            },
            {
                "title": "Shadow Two Customer Discovery Calls",
                "description": "Capture pain points and share notes.",
                "categoryId": prod_cats[0]["id"],
                "priority": "MEDIUM",
                "estimateHours": 2.5,
                "dueInDays": 6,
                "sortOrder": 1,
            },
        ],
    })

    # 4. Recruits (3 active + 1 pending)
    alex = ensure_user(
        api, admin_tok, "Alex Rivera", alex_email,
        demo_password, role="RECRUIT", department_id=eng["id"], manager_id=maya["id"]
    )
    ensure_user(
        api, admin_tok, "Samira Khan", samira_email,
        demo_password, role="RECRUIT", department_id=eng["id"], manager_id=maya["id"]
    )
    ensure_user(
        api, admin_tok, "Noah Silva", noah_email,
        demo_password, role="RECRUIT", department_id=prod["id"], manager_id=liam["id"]
    )
    ensure_user(
        api, admin_tok, "Jordan Perera (Pending)", jordan_email, demo_password
    )

    maya_tok = api.login(maya_email, demo_password)
    liam_tok = api.login(liam_email, demo_password)
    alex_tok = api.login(alex_email, demo_password)
    samira_tok = api.login(samira_email, demo_password)
    noah_tok = api.login(noah_email, demo_password)

    # Trigger manual checklist for Alex if not already run
    _, runs = api.request("GET", f"/checklists/{eng_manual_cl['id']}/runs", token=admin_tok)
    if not any(r["recruitId"] == alex["id"] for r in runs):
        api.request("POST", f"/checklists/{eng_manual_cl['id']}/runs", {"recruitId": alex["id"]}, token=maya_tok)

    today = date.today()
    td = str(today)

    # 5. Alex's activity (Engineering)
    _, alex_tasks = api.request("GET", "/tasks?size=50", token=alex_tok)
    alex_by_title = {t["title"]: t for t in alex_tasks["content"]}
    for title, tags, mins, note, day_off in [
        ("Set up local JDK 17, Node 20 & IDE", ["setup", "backend", "week-1"], 105, "Installed JDK 17 and verified tests", 2),
        ("Read Architecture & Security Guidelines", ["architecture", "onboarding"], 90, "Reviewed architecture and RBAC", 1),
    ]:
        t = alex_by_title.get(title)
        if t:
            if not t.get("tags"):
                _, t = api.request("PATCH", f"/tasks/{t['id']}", {"tags": tags, "version": t["version"]}, token=maya_tok)
            _, entries = api.request("GET", f"/tasks/{t['id']}/time-entries", token=alex_tok)
            if not entries:
                api.request("POST", f"/tasks/{t['id']}/time-entries", {
                    "entryDate": str(today - timedelta(days=day_off)), "minutes": mins, "note": note
                }, token=alex_tok)
            if t["status"] == "TODO":
                _, t = api.request("PATCH", f"/tasks/{t['id']}", {"status": "IN_PROGRESS", "version": t["version"]}, token=alex_tok)
            if t["status"] == "IN_PROGRESS":
                api.request("PATCH", f"/tasks/{t['id']}", {"status": "COMPLETED", "version": t["version"]}, token=alex_tok)

    t2 = alex_by_title.get("Ship First Bugfix PR")
    if t2:
        if not t2.get("tags"):
            _, t2 = api.request("PATCH", f"/tasks/{t2['id']}", {"tags": ["git", "pr-review"], "version": t2["version"]}, token=maya_tok)
        if t2["status"] == "TODO":
            _, t2 = api.request("PATCH", f"/tasks/{t2['id']}", {"status": "IN_PROGRESS", "version": t2["version"]}, token=alex_tok)
            api.request("POST", f"/tasks/{t2['id']}/time-entries", {
                "entryDate": td, "minutes": 135, "note": "Implemented fix and unit tests"
            }, token=alex_tok)
            api.request("POST", f"/tasks/{t2['id']}/comments", {
                "body": "Great progress on the first PR — ping me when ready for review."
            }, token=maya_tok)

    overdue_task = ensure_task(api, alex_tok, "Configure Staging VPN & SSO Access", {
        "entryDate": str(today - timedelta(days=5)),
        "title": "Configure Staging VPN & SSO Access",
        "description": "Verify VPN profile and test staging dashboard login.",
        "categoryId": eng_cats[0]["id"],
        "priority": "HIGH",
        "dueDate": str(today - timedelta(days=3)),
        "estimateHours": 1.5,
        "tags": ["vpn", "security", "blocker"],
    })
    if overdue_task["status"] == "DRAFT":
        _, overdue_task = api.request("PATCH", f"/tasks/{overdue_task['id']}", {"status": "TODO", "version": overdue_task["version"]}, token=alex_tok)

    blocker_issue = ensure_issue(api, alex_tok, "Staging VPN Certificate Fails on Ubuntu", {
        "entryDate": str(today - timedelta(days=2)),
        "title": "Staging VPN Certificate Fails on Ubuntu",
        "description": "OpenVPN handshake returns TLS auth error when connecting to staging.",
        "severity": "HIGH",
        "tags": ["vpn", "security", "infra"],
    })
    if blocker_issue["status"] == "DRAFT":
        _, blocker_issue = api.request("PATCH", f"/issues/{blocker_issue['id']}", {"status": "OPEN", "version": blocker_issue["version"]}, token=alex_tok)
        api.request("POST", f"/issues/{blocker_issue['id']}/comments", {
            "body": "Escalated to IT infra; waiting for updated client cert."
        }, token=maya_tok)

    if overdue_task["status"] != "BLOCKED":
        api.request("POST", f"/tasks/{overdue_task['id']}/links", {"issueId": blocker_issue["id"], "version": overdue_task["version"]}, token=alex_tok)
        _, overdue_task = api.request("GET", f"/tasks/{overdue_task['id']}", token=alex_tok)
        api.request("PATCH", f"/tasks/{overdue_task['id']}", {"status": "BLOCKED", "version": overdue_task["version"]}, token=alex_tok)

    ensure_task(api, alex_tok, "Draft: Document Local Postgres Tips", {
        "entryDate": td,
        "title": "Draft: Document Local Postgres Tips",
        "description": "Personal notes before publishing to the team.",
        "categoryId": eng_cats[0]["id"],
        "priority": "LOW",
        "tags": ["postgres", "docs"],
    })

    ensure_resolved_issue(
        api,
        alex_tok,
        "Missing Maven Mirror Credentials",
        {
            "entryDate": str(today - timedelta(days=4)),
            "title": "Missing Maven Mirror Credentials",
            "description": "Could not download internal starter artifact on day 1.",
            "severity": "MEDIUM",
            "tags": ["maven", "setup"],
        },
        "Added Maven mirror credentials to ~/.m2/settings.xml and verified build.",
    )
    ensure_resolved_issue(
        api,
        alex_tok,
        "IDE Prettier & ESLint Config Mismatch",
        {
            "entryDate": str(today - timedelta(days=2)),
            "title": "IDE Prettier & ESLint Config Mismatch",
            "description": "Auto-format on save produced conflicting line endings in frontend files.",
            "severity": "LOW",
            "tags": ["frontend", "setup"],
        },
        "Enabled workspace ESLint + Prettier config in IDE settings.",
    )

    fb1 = ensure_feedback(api, alex_tok, "Week 1 Engineering Onboarding Experience", {
        "entryDate": td,
        "subject": "Week 1 Engineering Onboarding Experience",
        "details": "The automated checklist and buddy pairing made environment setup smooth and predictable.",
        "type": "POSITIVE",
    })
    if fb1["status"] == "DRAFT":
        api.request("PATCH", f"/feedback/{fb1['id']}", {"status": "SUBMITTED", "version": fb1["version"]}, token=alex_tok)
        api.request("POST", f"/feedback/{fb1['id']}/comments", {"body": "Thanks Alex! Glad the checklist helped."}, token=maya_tok)

    ensure_feedback(api, alex_tok, "Draft: Ideas for Faster VPN Provisioning", {
        "entryDate": td,
        "subject": "Draft: Ideas for Faster VPN Provisioning",
        "details": "Still collecting notes before submitting.",
        "type": "SUGGESTION",
    })

    n1 = ensure_note(api, alex_tok, "Useful Dev Commands & Ports", {
        "entryDate": td,
        "title": "Useful Dev Commands & Ports",
        "content": "Backend runs on 8080, Vite frontend on 5173, Swagger UI at /swagger-ui.html.",
        "tags": ["setup", "cheatsheet"],
    })
    if n1["status"] == "PRIVATE":
        api.request("POST", f"/notes/{n1['id']}/share", {"version": n1["version"]}, token=alex_tok)

    ensure_note(api, alex_tok, "1:1 Questions for Maya (Private)", {
        "entryDate": td,
        "title": "1:1 Questions for Maya (Private)",
        "content": "Ask about Q2 architecture roadmap and mentorship pairing.",
        "tags": ["1-on-1", "career"],
    })

    # 6. Samira's activity (Engineering)
    _, sam_tasks = api.request("GET", "/tasks?size=50", token=samira_tok)
    sam_by_title = {t["title"]: t for t in sam_tasks["content"]}
    st0 = sam_by_title.get("Set up local JDK 17, Node 20 & IDE")
    if st0:
        if not st0.get("tags"):
            _, st0 = api.request("PATCH", f"/tasks/{st0['id']}", {"tags": ["setup", "week-1"], "version": st0["version"]}, token=maya_tok)
        _, entries = api.request("GET", f"/tasks/{st0['id']}/time-entries", token=samira_tok)
        if not entries:
            api.request("POST", f"/tasks/{st0['id']}/time-entries", {
                "entryDate": str(today - timedelta(days=1)), "minutes": 120, "note": "Completed setup"
            }, token=samira_tok)
        if st0["status"] == "TODO":
            _, st0 = api.request("PATCH", f"/tasks/{st0['id']}", {"status": "IN_PROGRESS", "version": st0["version"]}, token=samira_tok)
        if st0["status"] == "IN_PROGRESS":
            api.request("PATCH", f"/tasks/{st0['id']}", {"status": "COMPLETED", "version": st0["version"]}, token=samira_tok)

    sam_issue = ensure_issue(api, samira_tok, "Slow Docker Image Pull on Corporate Wi-Fi", {
        "entryDate": str(today - timedelta(days=1)),
        "title": "Slow Docker Image Pull on Corporate Wi-Fi",
        "description": "MariaDB test container takes >4 minutes to pull.",
        "severity": "CRITICAL",
        "tags": ["docker", "infra"],
    })
    if sam_issue["status"] == "DRAFT":
        api.request("PATCH", f"/issues/{sam_issue['id']}", {"status": "OPEN", "version": sam_issue["version"]}, token=samira_tok)

    ensure_resolved_issue(
        api,
        samira_tok,
        "Local PostgreSQL Port 5432 Conflict",
        {
            "entryDate": str(today - timedelta(days=3)),
            "title": "Local PostgreSQL Port 5432 Conflict",
            "description": "System PostgreSQL service blocked Docker container binding on port 5432.",
            "severity": "MEDIUM",
            "tags": ["postgres", "setup"],
        },
        "Stopped system postgresql service and verified Docker Postgres container starts cleanly.",
    )
    ensure_resolved_issue(
        api,
        samira_tok,
        "Missing Access to Staging Logs",
        {
            "entryDate": str(today - timedelta(days=2)),
            "title": "Missing Access to Staging Logs",
            "description": "Log viewer returned 403 when checking staging deployment health.",
            "severity": "HIGH",
            "tags": ["access", "infra"],
        },
        "IT granted read-only engineering log group membership; verified staging logs load.",
    )

    fb2 = ensure_feedback(api, samira_tok, "Docker & CI Documentation Gaps", {
        "entryDate": td,
        "subject": "Docker & CI Documentation Gaps",
        "details": "Needed extra help finding the local registry mirror settings.",
        "type": "CONCERN",
    })
    if fb2["status"] == "DRAFT":
        api.request("PATCH", f"/feedback/{fb2['id']}", {"status": "SUBMITTED", "version": fb2["version"]}, token=samira_tok)

    n2 = ensure_note(api, samira_tok, "Database Migration Checklist", {
        "entryDate": td,
        "title": "Database Migration Checklist",
        "content": "Always verify Liquibase migrations against H2, PostgreSQL, and MariaDB.",
        "tags": ["liquibase", "database"],
    })
    if n2["status"] == "PRIVATE":
        api.request("POST", f"/notes/{n2['id']}/share", {"version": n2["version"]}, token=samira_tok)

    # 7. Noah's activity (Product)
    _, noah_tasks = api.request("GET", "/tasks?size=50", token=noah_tok)
    noah_by_title = {t["title"]: t for t in noah_tasks["content"]}
    nt0 = noah_by_title.get("Review Q1-Q4 Product Roadmap")
    if nt0:
        if not nt0.get("tags"):
            _, nt0 = api.request("PATCH", f"/tasks/{nt0['id']}", {"tags": ["roadmap", "product"], "version": nt0["version"]}, token=liam_tok)
        _, entries = api.request("GET", f"/tasks/{nt0['id']}/time-entries", token=noah_tok)
        if not entries:
            api.request("POST", f"/tasks/{nt0['id']}/time-entries", {
                "entryDate": td, "minutes": 90, "note": "Reviewed V1-V3 roadmap"
            }, token=noah_tok)
        if nt0["status"] == "TODO":
            _, nt0 = api.request("PATCH", f"/tasks/{nt0['id']}", {"status": "IN_PROGRESS", "version": nt0["version"]}, token=noah_tok)
        if nt0["status"] == "IN_PROGRESS":
            api.request("PATCH", f"/tasks/{nt0['id']}", {"status": "COMPLETED", "version": nt0["version"]}, token=noah_tok)

    noah_open_issue = ensure_issue(api, noah_tok, "Analytics Dashboard Export Access Pending", {
        "entryDate": str(today - timedelta(days=1)),
        "title": "Analytics Dashboard Export Access Pending",
        "description": "Unable to export cohort metrics from the BI workspace.",
        "severity": "MEDIUM",
        "tags": ["analytics", "access"],
    })
    if noah_open_issue["status"] == "DRAFT":
        api.request("PATCH", f"/issues/{noah_open_issue['id']}", {"status": "OPEN", "version": noah_open_issue["version"]}, token=noah_tok)

    ensure_resolved_issue(
        api,
        noah_tok,
        "Figma Design Library Permission Missing",
        {
            "entryDate": str(today - timedelta(days=3)),
            "title": "Figma Design Library Permission Missing",
            "description": "Could not inspect V3 prototype specs in the shared Product Figma team.",
            "severity": "LOW",
            "tags": ["figma", "access"],
        },
        "Design lead added viewer access to the Product Figma workspace.",
    )
    ensure_resolved_issue(
        api,
        noah_tok,
        "Product Wiki SSO Redirect Loop",
        {
            "entryDate": str(today - timedelta(days=2)),
            "title": "Product Wiki SSO Redirect Loop",
            "description": "Clicking onboarding docs links redirected back to the SSO login screen.",
            "severity": "HIGH",
            "tags": ["sso", "docs"],
        },
        "Cleared stale SAML session cookie and confirmed SSO group provisioning completed.",
    )

    fb3 = ensure_feedback(api, noah_tok, "Product Discovery Shadowing", {
        "entryDate": td,
        "subject": "Product Discovery Shadowing",
        "details": "Customer calls were insightful; would love a glossary of domain terms.",
        "type": "SUGGESTION",
    })
    if fb3["status"] == "DRAFT":
        api.request("PATCH", f"/feedback/{fb3['id']}", {"status": "SUBMITTED", "version": fb3["version"]}, token=noah_tok)

    n3 = ensure_note(api, noah_tok, "Key Customer Themes from Discovery", {
        "entryDate": td,
        "title": "Key Customer Themes from Discovery",
        "content": "Managers want faster visibility into blocked tasks and checklist completion.",
        "tags": ["product", "customers"],
    })
    if n3["status"] == "PRIVATE":
        api.request("POST", f"/notes/{n3['id']}/share", {"version": n3["version"]}, token=noah_tok)

    # 8. Guarantee every recruit has data across every status, priority, severity, and feedback type
    ensure_full_coverage(api, alex_tok, "Alex", eng_cats[0]["id"], today)
    ensure_full_coverage(api, samira_tok, "Samira", eng_cats[0]["id"], today)
    ensure_full_coverage(api, noah_tok, "Noah", prod_cats[0]["id"], today)

    print("Demo data seeded successfully (using the configured demo password).")
    print(f"  Admin:    {priya_email}")
    print(f"  Managers: {maya_email} (Engineering), {liam_email} (Product)")
    print(f"  Recruits: {alex_email}, {samira_email}, {noah_email}")
    print(f"  Pending:  {jordan_email}")


def main() -> int:
    parser = argparse.ArgumentParser(description="Seed Onboarding Diary demo data via REST API.")
    parser.add_argument("--api", default="http://localhost:8080/api", help="Backend API base URL")
    parser.add_argument("--admin-email", default="admin@onboardingdiary.local", help="Existing Admin email")
    parser.add_argument("--admin-password", default=os.environ.get("ADMIN_PASSWORD", "Admin123!"), help="Existing Admin password (or ADMIN_PASSWORD env var)")
    parser.add_argument(
        "--demo-password",
        default=os.environ.get("DEMO_PASSWORD"),
        help="Password for created demo accounts (or DEMO_PASSWORD env var; required for non-localhost targets, defaults to DemoPass1! on localhost)",
    )
    parser.add_argument("--demo-domain", default="demo.local", help="Email domain for created demo accounts (must be allowed by signup domain allowlist)")
    args = parser.parse_args()
    demo_password = args.demo_password
    if not demo_password:
        if not _is_loopback_url(args.api):
            parser.error("--demo-password (or DEMO_PASSWORD) is required when targeting a non-localhost API.")
        demo_password = "DemoPass1!"
    seed(args.api, args.admin_email, args.admin_password, demo_password, args.demo_domain)
    return 0


if __name__ == "__main__":
    sys.exit(main())
