-- =============================================================================
-- VinCalibre - MySQL roles and least-privilege accounts
-- Run as MySQL root AFTER schema.sql and objects.sql. Safe to re-run.
-- The app runs this file at startup and fills in the passwords (see DatabaseSetup.java).
-- Only if you run it by hand: replace the three CHANGE_ME texts in your own copy, and never commit real passwords.
--
--   Account            Role                 Can do
--   vincalibre_admin   vincalibre_dba       staff accounts and audit log pages; everything inside `vincalibre`,
--                                           nothing outside it
--   vincalibre_app     vincalibre_runtime   login, catalog, members, circulation: no DDL, cannot delete
--                                           loans or reservations, cannot change an account's role,
--                                           can add audit rows but not read or edit them
--   vincalibre_report  vincalibre_reader    report pages: read-only, and cannot read password hashes
--                                           or phone numbers
--
-- objects.sql itself is still loaded as root: with binary logging on (the MySQL
-- default) creating triggers and procedures needs a server-wide privilege.
-- =============================================================================

CREATE ROLE IF NOT EXISTS 'vincalibre_dba', 'vincalibre_runtime', 'vincalibre_reader';

-- Start from nothing, so that a permission removed from this file is also removed from an existing database
REVOKE ALL PRIVILEGES, GRANT OPTION FROM 'vincalibre_runtime', 'vincalibre_reader';

-- Administrator: full control of this one database
GRANT ALL PRIVILEGES ON vincalibre.* TO 'vincalibre_dba';

-- Application: CRUD on tables, read views, execute circulation procedures
-- Column-level UPDATE: `role` is left out, so only vincalibre_admin can promote or demote an account
GRANT SELECT, INSERT, UPDATE (full_name, email, password_hash, account_status, phone_encrypted)
  ON vincalibre.user_account TO 'vincalibre_runtime';
GRANT SELECT, INSERT, UPDATE, DELETE ON vincalibre.category TO 'vincalibre_runtime';
GRANT SELECT, INSERT, UPDATE, DELETE ON vincalibre.author TO 'vincalibre_runtime';
GRANT SELECT, INSERT, UPDATE, DELETE ON vincalibre.book TO 'vincalibre_runtime';
GRANT SELECT, INSERT, UPDATE, DELETE ON vincalibre.book_author TO 'vincalibre_runtime';
GRANT SELECT, INSERT, UPDATE, DELETE ON vincalibre.book_copy TO 'vincalibre_runtime';
GRANT SELECT, INSERT, UPDATE ON vincalibre.loan TO 'vincalibre_runtime';
GRANT SELECT, INSERT, UPDATE ON vincalibre.reservation TO 'vincalibre_runtime';
GRANT INSERT ON vincalibre.audit_log TO 'vincalibre_runtime';
GRANT SELECT ON vincalibre.v_catalog_availability TO 'vincalibre_runtime';
GRANT SELECT ON vincalibre.v_overdue_loans TO 'vincalibre_runtime';
GRANT EXECUTE ON PROCEDURE vincalibre.sp_checkout_book TO 'vincalibre_runtime';
GRANT EXECUTE ON PROCEDURE vincalibre.sp_return_book TO 'vincalibre_runtime';

-- Reporting: read-only on catalog/circulation tables and views
-- Only the columns the reports use: member counts, and the name of the librarian who issued a loan
GRANT SELECT (account_id, full_name, role, account_status) ON vincalibre.user_account TO 'vincalibre_reader';
GRANT SELECT ON vincalibre.book TO 'vincalibre_reader';
GRANT SELECT ON vincalibre.category TO 'vincalibre_reader';
GRANT SELECT ON vincalibre.author TO 'vincalibre_reader';
GRANT SELECT ON vincalibre.book_author TO 'vincalibre_reader';
GRANT SELECT ON vincalibre.book_copy TO 'vincalibre_reader';
GRANT SELECT ON vincalibre.loan TO 'vincalibre_reader';
GRANT SELECT ON vincalibre.reservation TO 'vincalibre_reader';
GRANT SELECT ON vincalibre.v_catalog_availability TO 'vincalibre_reader';
GRANT SELECT ON vincalibre.v_overdue_loans TO 'vincalibre_reader';

-- Accounts. IF NOT EXISTS keeps the password of an account that already exists.
-- The CHANGE_ME texts are placeholders. Leave them as they are: at startup the app replaces each one with a
-- random password, then sets the real passwords from application-local.properties:
-- DB_ADMIN_PASSWORD, DB_PASSWORD (for vincalibre_app) and DB_REPORT_PASSWORD.
CREATE USER IF NOT EXISTS 'vincalibre_admin'@'localhost' IDENTIFIED BY 'CHANGE_ME_ADMIN_PASSWORD';
CREATE USER IF NOT EXISTS 'vincalibre_app'@'localhost' IDENTIFIED BY 'CHANGE_ME_APP_PASSWORD';
CREATE USER IF NOT EXISTS 'vincalibre_report'@'localhost' IDENTIFIED BY 'CHANGE_ME_REPORT_PASSWORD';

GRANT 'vincalibre_dba' TO 'vincalibre_admin'@'localhost';
GRANT 'vincalibre_runtime' TO 'vincalibre_app'@'localhost';
GRANT 'vincalibre_reader' TO 'vincalibre_report'@'localhost';

-- Switch each account's role on automatically at login
SET DEFAULT ROLE ALL TO
  'vincalibre_admin'@'localhost', 'vincalibre_app'@'localhost', 'vincalibre_report'@'localhost';
