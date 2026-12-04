-- V002: users, roles, permissions, refresh tokens. Roles are data, so new roles
-- (lab technician, pharmacist, accountant) need no code change.

CREATE TABLE permissions (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code        VARCHAR(60)  NOT NULL UNIQUE,
    description VARCHAR(200) NOT NULL
);

CREATE TABLE roles (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code        VARCHAR(40)  NOT NULL UNIQUE,
    name        VARCHAR(80)  NOT NULL,
    description VARCHAR(200),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE role_permissions (
    role_id       UUID NOT NULL REFERENCES roles (id),
    permission_id UUID NOT NULL REFERENCES permissions (id),
    PRIMARY KEY (role_id, permission_id)
);

CREATE TABLE users (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    clinic_id             UUID REFERENCES clinics (id),
    email                 VARCHAR(254) NOT NULL,
    full_name             VARCHAR(150) NOT NULL,
    password_hash         VARCHAR(255) NOT NULL,
    status                VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    must_change_password  BOOLEAN      NOT NULL DEFAULT TRUE,
    failed_login_attempts INTEGER      NOT NULL DEFAULT 0,
    locked_until          TIMESTAMPTZ,
    last_login_at         TIMESTAMPTZ,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by            UUID,
    updated_by            UUID,
    version               BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT chk_users_status CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT chk_users_email_lower CHECK (email = lower(email))
);
-- Users are deactivated, never deleted (audit trail references them).
CREATE UNIQUE INDEX uq_users_email ON users (email);

CREATE TABLE user_roles (
    user_id UUID NOT NULL REFERENCES users (id),
    role_id UUID NOT NULL REFERENCES roles (id),
    PRIMARY KEY (user_id, role_id)
);
CREATE INDEX idx_user_roles_role ON user_roles (role_id);

-- Only a hash of the refresh token is stored. family_id groups a rotation chain so a
-- reused (stolen) token can revoke the whole chain.
CREATE TABLE refresh_tokens (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID        NOT NULL REFERENCES users (id),
    family_id   UUID        NOT NULL,
    token_hash  VARCHAR(64) NOT NULL UNIQUE,
    expires_at  TIMESTAMPTZ NOT NULL,
    revoked_at  TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_refresh_tokens_user   ON refresh_tokens (user_id);
CREATE INDEX idx_refresh_tokens_family ON refresh_tokens (family_id);

-- Seed: permissions for this phase (later phases add theirs in their own migrations).
INSERT INTO permissions (code, description) VALUES
    ('USER_READ',  'View users'),
    ('USER_WRITE', 'Create, update and deactivate users, reset passwords'),
    ('ROLE_READ',  'View roles and permissions'),
    ('AUDIT_READ', 'View the audit log');

INSERT INTO roles (code, name, description) VALUES
    ('ADMINISTRATOR', 'Administrator', 'Manages users, roles and system settings'),
    ('DOCTOR',        'Doctor',        'Conducts consultations'),
    ('RECEPTIONIST',  'Receptionist',  'Registers patients and manages appointments'),
    ('NURSE',         'Nurse',         'Performs assessments and records vital signs');

-- Administrator receives every permission that exists in this phase.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p WHERE r.code = 'ADMINISTRATOR';
