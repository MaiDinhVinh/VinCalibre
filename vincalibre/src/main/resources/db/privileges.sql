-- =============================================================================
-- VinCalibre - Least-Privilege MySQL Accounts (Optional Security Setup)
-- Run as MySQL root AFTER schema.sql and objects.sql.
-- Replace placeholder passwords before executing in your environment.
-- =============================================================================

CREATE USER IF NOT EXISTS 'vincalibre_app'@'localhost' IDENTIFIED BY 'CHANGE_ME_APP_PASSWORD';
CREATE USER IF NOT EXISTS 'vincalibre_report'@'localhost' IDENTIFIED BY 'CHANGE_ME_REPORT_PASSWORD';

-- Application account: CRUD on tables, read views, execute circulation procedures
GRANT SELECT, INSERT, UPDATE, DELETE ON vincalibre.user_account TO 'vincalibre_app'@'localhost';
GRANT SELECT, INSERT, UPDATE, DELETE ON vincalibre.category TO 'vincalibre_app'@'localhost';
GRANT SELECT, INSERT, UPDATE, DELETE ON vincalibre.author TO 'vincalibre_app'@'localhost';
GRANT SELECT, INSERT, UPDATE, DELETE ON vincalibre.book TO 'vincalibre_app'@'localhost';
GRANT SELECT, INSERT, UPDATE, DELETE ON vincalibre.book_author TO 'vincalibre_app'@'localhost';
GRANT SELECT, INSERT, UPDATE, DELETE ON vincalibre.book_copy TO 'vincalibre_app'@'localhost';
GRANT SELECT, INSERT, UPDATE ON vincalibre.loan TO 'vincalibre_app'@'localhost';
GRANT SELECT, INSERT, UPDATE ON vincalibre.reservation TO 'vincalibre_app'@'localhost';
GRANT SELECT, INSERT ON vincalibre.audit_log TO 'vincalibre_app'@'localhost';
GRANT SELECT ON vincalibre.v_catalog_availability TO 'vincalibre_app'@'localhost';
GRANT SELECT ON vincalibre.v_overdue_loans TO 'vincalibre_app'@'localhost';
GRANT EXECUTE ON PROCEDURE vincalibre.sp_checkout_book TO 'vincalibre_app'@'localhost';
GRANT EXECUTE ON PROCEDURE vincalibre.sp_return_book TO 'vincalibre_app'@'localhost';

-- Reporting account: read-only access on catalog/circulation tables and views
GRANT SELECT ON vincalibre.book TO 'vincalibre_report'@'localhost';
GRANT SELECT ON vincalibre.category TO 'vincalibre_report'@'localhost';
GRANT SELECT ON vincalibre.author TO 'vincalibre_report'@'localhost';
GRANT SELECT ON vincalibre.book_author TO 'vincalibre_report'@'localhost';
GRANT SELECT ON vincalibre.book_copy TO 'vincalibre_report'@'localhost';
GRANT SELECT ON vincalibre.loan TO 'vincalibre_report'@'localhost';
GRANT SELECT ON vincalibre.reservation TO 'vincalibre_report'@'localhost';
GRANT SELECT ON vincalibre.v_catalog_availability TO 'vincalibre_report'@'localhost';
GRANT SELECT ON vincalibre.v_overdue_loans TO 'vincalibre_report'@'localhost';

FLUSH PRIVILEGES;
