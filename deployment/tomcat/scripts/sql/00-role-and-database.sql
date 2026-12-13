-- One-time bootstrap, run as the PostgreSQL superuser by scripts/setup-database.sh
-- (which passes the password from conf/candidatelite.properties as :app_password).
-- Creates the application role and the single application database "candidatelite":
--   schema public   -> AAA tables + tenant registry (created by Flyway at startup)
--   schema db<org id> -> one per company (created by the application at sign-up)
-- Safe to re-run: it never drops anything.
\set ON_ERROR_STOP on

SELECT 'CREATE ROLE candidatelite_app LOGIN CREATEDB NOSUPERUSER NOCREATEROLE NOREPLICATION'
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'candidatelite_app') \gexec

ALTER ROLE candidatelite_app WITH PASSWORD :app_password;

SELECT 'CREATE DATABASE candidatelite OWNER candidatelite_app ENCODING ''UTF8'''
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'candidatelite') \gexec

-- Only the application role may connect
REVOKE ALL ON DATABASE candidatelite FROM PUBLIC;

\connect candidatelite
-- The app role owns public; nobody else may create objects in it
ALTER SCHEMA public OWNER TO candidatelite_app;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
