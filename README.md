# Clinic Management System (CMS)

Web platform for the daily operations of a single general clinic. Modular monolith:
Spring Boot 3/4 (Java 21) + PostgreSQL + Angular.

## Prerequisites
Java 21, Node 22+, Docker. (Maven is provided by `./mvnw`.)

## Run locally
```bash
cp .env.example .env          # then set DB_PASSWORD and CMS_JWT_SECRET (32+ chars)
docker compose up -d db       # PostgreSQL on localhost:5432
cd backend && ./mvnw spring-boot:run     # API on :8080 (needs DB_PASSWORD and CMS_JWT_SECRET in env)
cd frontend && npm install && npm start  # UI on :4200
```
First sign-in: use `CMS_BOOTSTRAP_ADMIN_EMAIL` / `CMS_BOOTSTRAP_ADMIN_PASSWORD` from `.env` (shown as `CMS_BOOTSTRAP_ADMIN_NAME`); you are asked to choose a new password straight away. This only happens on an empty database.
The UI dev server proxies `/api` to the backend on :8080 (`frontend/proxy.conf.json`).

- Health: http://localhost:8080/actuator/health
- API docs: http://localhost:8080/swagger-ui.html

## Tests
```bash
cd backend && ./mvnw verify    # uses Testcontainers (Docker must be running)
cd frontend && npm test
```

## Documentation
See [docs/](docs/): ARCHITECTURE, DATABASE_DESIGN, SECURITY, DEVELOPMENT_ROADMAP, and others.
Current status: **Phase 2 complete** (sign-in, roles and permissions, user management, audit log). Next: Phase 3 (patients).

## Docs index
- [SRS](docs/SRS.md), [Architecture](docs/ARCHITECTURE.md), [Database](docs/DATABASE_DESIGN.md)
- [API](docs/API_DOCUMENTATION.md), [Security](docs/SECURITY.md), [Testing](docs/TESTING_STRATEGY.md)
- [Roadmap](docs/DEVELOPMENT_ROADMAP.md), [Deployment](docs/DEPLOYMENT.md)
