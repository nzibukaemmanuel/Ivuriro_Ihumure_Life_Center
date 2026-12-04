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

Endpoints are documented here as each phase ships.
