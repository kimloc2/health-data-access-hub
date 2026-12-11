-- One database per service: workspace-service gets its own database and its own login.
-- Postgres runs this file automatically only when the data volume is created for the first time.
-- The same file can be run again by hand; every step checks first, so nothing is created twice.

-- Create the login role for workspace-service, unless it already exists (local demo password only)
SELECT 'CREATE ROLE workspace_app LOGIN PASSWORD ''workspace_app_local'''
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'workspace_app')\gexec

-- Create the database owned by that role, unless it already exists
SELECT 'CREATE DATABASE workspace_db OWNER workspace_app'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'workspace_db')\gexec

-- Ordinary roles may not connect to it; only the owner (and the admin) can
REVOKE CONNECT ON DATABASE workspace_db FROM PUBLIC;
