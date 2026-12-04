# Operations Runbook (V2)

This runbook covers the V2 operational features: outgoing email (SMTP), two-factor authentication (TOTP), email verification, account recovery and the expired-data cleanup job. Every setting is listed in the [README configuration reference](../README.md#configuration).

## 1. SMTP (outgoing email)

### 1.1 Enable email

Email is off while `APP_MAIL_HOST` is empty. To turn it on, set all of:

| Variable | Notes |
|---|---|
| `APP_MAIL_HOST` | SMTP server host |
| `APP_MAIL_SECURITY` | `STARTTLS` (default), `SSL` or `NONE` |
| `APP_MAIL_PORT` | Optional; defaults to 587 / 465 / 25 for `STARTTLS` / `SSL` / `NONE` |
| `APP_MAIL_USERNAME`, `APP_MAIL_PASSWORD` | Required; the password is never logged, returned by the API or shown in notifications |
| `APP_MAIL_FROM_ADDRESS` | Required sender address |
| `APP_PUBLIC_BASE_URL` | Required absolute `http(s)` URL of the frontend; used to build verification and reset links |

Startup fails with a clear message when the SMTP settings are invalid, for example a missing sender address or a relative `APP_PUBLIC_BASE_URL`.

### 1.2 Health check and Admin alerts

- A connectivity check runs at startup and every `APP_MAIL_HEALTH_CHECK_INTERVAL` (default `PT15M`, minimum `PT1M`).
- When a check changes the status to failed, one `SMTP_CONNECTIVITY_FAILURE` Admin notification is created. Repeated failed checks do not create more notifications.
- While the latest check has failed, the Admin Dashboard System row shows an SMTP warning with the last check time and a short, sanitized reason.
- A failed delivery of a single email creates an `EMAIL_DELIVERY_FAILURE` notification.
- Log lines: `SMTP connectivity check to <host:port> failed: <reason>` (`WARN`) and `SMTP connectivity to <host:port> recovered` (`INFO`).

### 1.3 Troubleshooting

| Symptom | Check |
|---|---|
| Dashboard SMTP warning; sign-up returns `503` while email verification is on | SMTP host reachable from the server; port and `APP_MAIL_SECURITY` match; credentials valid. Sign-ups that need an email are rolled back, so no half-created accounts remain |
| Links in emails point to the wrong host | `APP_PUBLIC_BASE_URL` |
| Warning stays after a fix | The status refreshes on the next scheduled check, or within 1 minute when an email is sent |

Acknowledge resolved notifications on the Admin **Notifications** page so the nav badge and the Unacknowledged Notifications counter reset.

## 2. Two-factor authentication (TOTP)

### 2.1 Policy

`APP_SECURITY_TOTP_POLICY_ADMIN`, `_MANAGER` and `_RECRUIT` each take `NOT_AVAILABLE`, `OPTIONAL` (default) or `MANDATORY`. With `MANDATORY`, users without an enrollment are sent to enrollment right after their password is accepted.

### 2.2 Encryption key

`APP_SECURITY_TOTP_ENCRYPTION_KEY` (Base64 of 32 random bytes, `openssl rand -base64 32`) encrypts the stored TOTP secrets. It is required outside `dev`/`test`.

- Store it with your other secrets and back it up.
- **Changing or losing it breaks every existing enrollment.** Affected users must be reset (Section 2.3) and enroll again.

### 2.3 Lost authenticator

| Situation | Action |
|---|---|
| User still has a recovery code | They sign in with it (each of the 10 codes works once), then re-enroll or regenerate codes on the **Account** page |
| User has no device and no codes | An Admin opens **Manage Users → user → User Account Detail** and uses **Reset two-factor**. The user's sessions are revoked and they enroll again at next sign-in if the policy requires it |
| The only Admin is locked out | Emergency reset below |

### 2.4 Emergency reset (`APP_SECURITY_TOTP_RESET_EMAIL`)

1. Set `APP_SECURITY_TOTP_RESET_EMAIL=<admin-email>` and restart the backend.
2. Confirm the `WARN` log line `EMERGENCY TOTP RESET: removed two-factor enrollment and recovery codes for <email> …`. If the log says no user or no enrollment was found, check the email address.
3. **Remove the variable and restart again.** While it is set, every restart resets that user.
4. Sign in with the password and enroll again.

## 3. Email verification and account recovery

| Feature | Setting | Behaviour |
|---|---|---|
| Email verification | `APP_SECURITY_EMAIL_VERIFICATION_ENABLED=true` (requires SMTP) | New sign-ups must open the link within 24 hours; until then they appear under **Awaiting Email Verification** and cannot be given a role. Resend is limited to once per minute |
| Forgot / Reset Password | Requires SMTP | Links expire after 30 minutes and work once; one request per minute per account; responses never reveal whether an email exists. Users with two-factor must also enter a code |
| Temporary password | Admin action on User Account Detail | Valid for 24 hours; the user must set a new password at next sign-in. All sessions are revoked |
| Allowed sign-up domains | `APP_SECURITY_SIGNUP_ALLOWED_EMAIL_DOMAINS` | Exact domains only, comma-separated; empty allows all |

Login rate limiting is not built in. Put an edge proxy or WAF limit on `/api/auth/**` (see the V2 risk register in `doc/PROJECT_PLAN.md`).

## 4. Expired-data cleanup job

Runs at startup and every `APP_CLEANUP_INTERVAL` (default `PT15M`, minimum `PT1M`). Each step runs in its own transaction; a failing step is logged and the others still run.

| Step | Removes |
|---|---|
| MFA challenges | Expired sign-in challenges (5-minute TTL) |
| TOTP setups | Unconfirmed enrollments (10-minute TTL) |
| Unverified accounts | Sign-ups not verified within 24 hours |
| Password reset tokens | Expired or used reset links |

Log line: `Expired data purge: <step>=<count>, …` (`INFO`); a count of `-1` marks a failed step (`ERROR` line above it).

## 5. Logs and responses

- Passwords, SMTP credentials, TOTP secrets, recovery codes and verification/reset tokens are never written to logs; the V2 regression suite checks this.
- Responses that carry tokens or secrets (sign-in, two-factor steps, TOTP setup and recovery codes, reset-link lookup) send `Cache-Control: no-store`.
- Admin security actions (role changes, resets, temporary passwords) appear only in `INFO` logs in V2; ship logs to your log store if you need an audit trail.
