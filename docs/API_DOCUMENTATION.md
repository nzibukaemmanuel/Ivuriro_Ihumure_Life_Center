# API Documentation

Base path: `/api/v1`. Interactive docs (OpenAPI): `/swagger-ui.html`, spec at `/v3/api-docs`.
Both are disabled in production.

## Conventions
- JSON request/response DTOs; entities are never exposed.
- Pagination: `page`, `size`, `sort`. Filtering via query parameters.
- Errors use one envelope:

```json
{ "timestamp": "...", "status": 400, "code": "VALIDATION_FAILED",
  "message": "Request validation failed", "path": "/api/v1/...",
  "violations": [{ "field": "name", "message": "must not be blank" }] }
```

| Status | Meaning |
|---|---|
| 400 | Validation failed |
| 401 | Not authenticated |
| 403 | Authenticated but not permitted |
| 404 | Resource not found |
| 409 | Business rule violated (e.g. double booking) |

## Authentication (`/api/v1/auth`)
Access token: JWT, 15 minutes, sent as `Authorization: Bearer <token>`. Refresh token: HttpOnly,
Secure, SameSite=Strict cookie `cms_refresh`, path `/api/v1/auth`, 7 days, rotated on every use.

| Method and path | Auth | Purpose |
|---|---|---|
| POST /login | none | Body `{email, password}`. Returns `{accessToken, tokenType, expiresAt, mustChangePassword}` and sets the refresh cookie. |
| POST /refresh | cookie + header `X-CMS-Client` | Rotates the cookie, returns a new access token with current permissions. |
| POST /logout | cookie + header `X-CMS-Client` | Revokes the session, clears the cookie. Always 204. |
| POST /change-password | bearer | Body `{currentPassword, newPassword}`. Ends all sessions, returns a fresh session. |
| GET /me | bearer | Current user: id, email, fullName, roles, permissions. |

Status codes: 401 `INVALID_CREDENTIALS` (same message for wrong password, unknown email, locked or
disabled account), 401 `INVALID_REFRESH_TOKEN`, 403 missing `X-CMS-Client`, 409 `WEAK_PASSWORD` /
`INVALID_CURRENT_PASSWORD` / `PASSWORD_REUSED`, 429 `RATE_LIMITED` (with `Retry-After`).
A user flagged `mustChangePassword` receives a token with no permissions: only `/change-password`
and `/me` work until the password is changed.

## Users and roles
Permissions: `USER_READ`, `USER_WRITE`, `ROLE_READ` (all held by Administrator only for now).

| Method and path | Permission | Purpose |
|---|---|---|
| GET /users | USER_READ | Paged list. Query: `search` (email or name), `status` (ACTIVE or DISABLED), `role` (code), `page` (from 0), `size` (max 100), `sort` (email, fullName, createdAt, status, lastLoginAt). |
| GET /users/{id} | USER_READ | One user. |
| POST /users | USER_WRITE | Body `{email, fullName, temporaryPassword, roleCodes[]}`. 201 with `Location`. The user must change the password at first login. |
| PUT /users/{id} | USER_WRITE | Body `{fullName, roleCodes[]}`. |
| POST /users/{id}/deactivate | USER_WRITE | Disables the account and ends all its sessions. Idempotent. |
| POST /users/{id}/activate | USER_WRITE | Re-enables the account and clears any lockout. |
| POST /users/{id}/reset-password | USER_WRITE | Body `{temporaryPassword}`. Ends all sessions, forces a change at next login. 204. |
| GET /roles | ROLE_READ | Roles with their permission codes. |

Paged responses: `{content[], page, size, totalElements, totalPages}`.
Rules (409): `SELF_DEACTIVATION`, `SELF_ROLE_CHANGE`, `SELF_PASSWORD_RESET`, `LAST_ADMINISTRATOR`,
`USER_EMAIL_TAKEN`, `UNKNOWN_ROLE`, `ROLE_REQUIRED`, `WEAK_PASSWORD`, `DATA_CONFLICT`.
400: `VALIDATION_FAILED`, `INVALID_SORT`, `INVALID_PARAMETER`, `MALFORMED_REQUEST`.

Further endpoints are documented here as each phase ships.
