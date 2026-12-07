-- Two database users, so a hole in the web application cannot rewrite history or change the schema.
--   owner    (your existing DB_USER)  owns the tables and runs the migrations. Used only by Flyway at start-up.
--   cms_runtime                       what the running application uses: read and write rows, nothing else.
-- cms_runtime can add to the audit log but never change or remove a line of it (the database also refuses this
-- through a trigger; this is the second lock). It cannot create, alter or drop tables.
--
-- Run once, as the owner:   psql "<owner URL>" -v runtime_password='<long random>' -f ops/least-privilege.sql
-- Then give the backend:    DB_USER=cms_runtime DB_PASSWORD=<that password>
--                           DB_MIGRATION_USER=<owner> DB_MIGRATION_PASSWORD=<owner password>
\set ON_ERROR_STOP on

SELECT 'CREATE ROLE cms_runtime LOGIN'
 WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'cms_runtime') \gexec
ALTER ROLE cms_runtime WITH LOGIN PASSWORD :'runtime_password' NOSUPERUSER NOCREATEDB NOCREATEROLE;

SELECT format('GRANT CONNECT ON DATABASE %I TO cms_runtime', current_database()) \gexec
GRANT USAGE ON SCHEMA public TO cms_runtime;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO cms_runtime;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO cms_runtime;
REVOKE ALL ON flyway_schema_history FROM cms_runtime;

-- Records that must only ever grow.
REVOKE UPDATE, DELETE, TRUNCATE ON audit_log FROM cms_runtime;
REVOKE UPDATE, DELETE, TRUNCATE ON patient_consents FROM cms_runtime;
REVOKE UPDATE, DELETE, TRUNCATE ON billing_entries FROM cms_runtime;
REVOKE UPDATE, DELETE, TRUNCATE ON price_changes FROM cms_runtime;

-- Tables and sequences created by future migrations get the same rights automatically.
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO cms_runtime;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO cms_runtime;
