-- =============================================================================
-- VinCalibre - before/after execution plans, on vincalibre_perf only.
-- Run after perf_setup.sql + objects.sql:
--   mysql -u root -p -t vincalibre_perf < src/main/resources/db/perf/perf_compare.sql
--
-- "Before" hides an index with ALTER INDEX ... INVISIBLE (the optimizer ignores it, nothing is
-- dropped); "after" makes it visible again. EXPLAIN ANALYZE really runs each query: the last
-- number in the top line's "actual time=a..b" is the total in milliseconds.
-- perf_setup.sql has just written these rows, so they are in memory for both runs. Exact times
-- differ per computer; compare the plans and the ratio.
-- =============================================================================
USE vincalibre_perf;

-- ---------- 1. Catalog page: view v_catalog_availability rewritten ----------
CREATE OR REPLACE VIEW v_catalog_availability_old AS
SELECT b.book_id, b.isbn, b.title, b.publication_year, b.category_id, c.name AS category_name, b.is_active,
       COUNT(bc.copy_id) AS total_copies,
       COALESCE(SUM(CASE WHEN bc.copy_status = 'IN_SERVICE' THEN 1 ELSE 0 END), 0) AS in_service_copies,
       COALESCE(SUM(CASE WHEN bc.copy_status = 'IN_SERVICE' AND ol.loan_id IS NOT NULL THEN 1 ELSE 0 END), 0) AS on_loan_copies,
       COALESCE(SUM(CASE WHEN bc.copy_status = 'IN_SERVICE' AND ol.loan_id IS NULL THEN 1 ELSE 0 END), 0) AS available_copies,
       (SELECT COUNT(*) FROM reservation r WHERE r.book_id = b.book_id AND r.status = 'PENDING') AS pending_reservations
  FROM book b
  JOIN category c ON c.category_id = b.category_id
  LEFT JOIN book_copy bc ON bc.book_id = b.book_id
  LEFT JOIN loan ol ON ol.copy_id = bc.copy_id AND ol.return_date IS NULL
 GROUP BY b.book_id, b.isbn, b.title, b.publication_year, b.category_id, c.name, b.is_active;

SELECT COUNT(*) AS rows_that_differ_between_old_and_new_view FROM (
  (SELECT * FROM v_catalog_availability_old EXCEPT SELECT * FROM v_catalog_availability)
  UNION ALL
  (SELECT * FROM v_catalog_availability EXCEPT SELECT * FROM v_catalog_availability_old)) d;

SELECT '1. CATALOG PAGE - BEFORE (join on copy_id + return_date)' AS step;
EXPLAIN ANALYZE SELECT * FROM v_catalog_availability_old v WHERE v.is_active = TRUE ORDER BY v.title, v.book_id LIMIT 12;
SELECT '1. CATALOG PAGE - AFTER (join on unique open_copy_id)' AS step;
EXPLAIN ANALYZE SELECT * FROM v_catalog_availability v WHERE v.is_active = TRUE ORDER BY v.title, v.book_id LIMIT 12;
DROP VIEW v_catalog_availability_old;

-- ---------- 2. Overdue report ----------
SELECT COUNT(*) AS overdue_loans FROM v_overdue_loans;
ALTER TABLE loan ALTER INDEX idx_loan_open_due INVISIBLE;
SELECT '2. OVERDUE REPORT - BEFORE (idx_loan_open_due hidden)' AS step;
EXPLAIN ANALYZE SELECT * FROM v_overdue_loans v ORDER BY v.due_date, v.loan_id LIMIT 20;
ALTER TABLE loan ALTER INDEX idx_loan_open_due VISIBLE;
SELECT '2. OVERDUE REPORT - AFTER' AS step;
EXPLAIN ANALYZE SELECT * FROM v_overdue_loans v ORDER BY v.due_date, v.loan_id LIMIT 20;

-- ---------- 3. Open loans of one member (runs on every checkout) ----------
ALTER TABLE loan ALTER INDEX idx_loan_member_open INVISIBLE;
ALTER TABLE loan ALTER INDEX idx_loan_open_due INVISIBLE;
SELECT '3. MEMBER OPEN LOANS - BEFORE (idx_loan_member_open and idx_loan_open_due hidden)' AS step;
EXPLAIN ANALYZE SELECT COUNT(*) FROM loan WHERE member_id = 500 AND return_date IS NULL;
ALTER TABLE loan ALTER INDEX idx_loan_member_open VISIBLE;
ALTER TABLE loan ALTER INDEX idx_loan_open_due VISIBLE;
SELECT '3. MEMBER OPEN LOANS - AFTER' AS step;
EXPLAIN ANALYZE SELECT COUNT(*) FROM loan WHERE member_id = 500 AND return_date IS NULL;

-- ---------- 4. Daily borrowing totals for the last 30 days ----------
SELECT COUNT(*) AS warm_up FROM loan WHERE checkout_date >= CURRENT_DATE - INTERVAL 30 DAY;
ALTER TABLE loan ALTER INDEX idx_loan_checkout_date INVISIBLE;
SELECT '4. DAILY TOTALS - BEFORE (idx_loan_checkout_date hidden)' AS step;
EXPLAIN ANALYZE SELECT DATE_FORMAT(l.checkout_date, '%Y-%m-%d') AS period, COUNT(*) AS total_checkouts
  FROM loan l WHERE l.checkout_date >= CURRENT_DATE - INTERVAL 30 DAY GROUP BY period ORDER BY period;
ALTER TABLE loan ALTER INDEX idx_loan_checkout_date VISIBLE;
SELECT '4. DAILY TOTALS - AFTER' AS step;
EXPLAIN ANALYZE SELECT DATE_FORMAT(l.checkout_date, '%Y-%m-%d') AS period, COUNT(*) AS total_checkouts
  FROM loan l WHERE l.checkout_date >= CURRENT_DATE - INTERVAL 30 DAY GROUP BY period ORDER BY period;
