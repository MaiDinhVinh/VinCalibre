-- =============================================================================
-- VinCalibre - large dataset for performance testing
-- Builds a SEPARATE database, `vincalibre_perf`. The demo data in `vincalibre`
-- is only read (table definitions), never changed. Safe to re-run.
--
-- Size: 5,000 books, 10,000 copies, 2,000 members, 50,000 returned loans plus
-- 1,500 open loans (300 of them overdue).
--
-- Run (needs schema.sql loaded first), from the vincalibre folder:
--   mysql -u root -p < src/main/resources/db/perf/perf_setup.sql
--   mysql -u root -p vincalibre_perf < src/main/resources/db/objects.sql
--   mysql -u root -p -t vincalibre_perf < src/main/resources/db/perf/perf_compare.sql
--
-- CREATE TABLE ... LIKE copies columns, CHECKs and indexes but not foreign keys,
-- which is fine here: we only measure reads.
-- =============================================================================
DROP DATABASE IF EXISTS vincalibre_perf;
CREATE DATABASE vincalibre_perf CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE vincalibre_perf;

CREATE TABLE user_account LIKE vincalibre.user_account;
CREATE TABLE category     LIKE vincalibre.category;
CREATE TABLE author       LIKE vincalibre.author;
CREATE TABLE book         LIKE vincalibre.book;
CREATE TABLE book_author  LIKE vincalibre.book_author;
CREATE TABLE book_copy    LIKE vincalibre.book_copy;
CREATE TABLE loan         LIKE vincalibre.loan;
CREATE TABLE reservation  LIKE vincalibre.reservation;
CREATE TABLE audit_log    LIKE vincalibre.audit_log;

-- Helper: the numbers 1..50000
CREATE TABLE seq (n INT PRIMARY KEY);
SET SESSION cte_max_recursion_depth = 50000;
INSERT INTO seq
WITH RECURSIVE r (n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM r WHERE n < 50000)
SELECT n FROM r;

INSERT INTO category (category_id, name)
SELECT n, CONCAT('Category ', n) FROM seq WHERE n <= 12;

INSERT INTO author (author_id, author_name)
SELECT n, CONCAT('Author ', n) FROM seq WHERE n <= 1000;

-- Account 1 is the librarian; 2..2001 are members. The hash is a dummy that nobody can log in with.
INSERT INTO user_account (account_id, full_name, email, password_hash, role, membership_date)
SELECT n, CONCAT('Perf User ', n), CONCAT('perf', n, '@vincalibre.test'),
       CONCAT('$2b$10$', REPEAT('x', 53)), IF(n = 1, 'LIBRARIAN', 'MEMBER'), '2021-01-01'
  FROM seq WHERE n <= 2001;

INSERT INTO book (book_id, title, publication_year, category_id)
SELECT n,
       CONCAT(ELT(1 + n % 10, 'Modern', 'Applied', 'Practical', 'Advanced', 'Essential',
                              'Digital', 'Classic', 'Complete', 'Visual', 'Concise'), ' ',
              ELT(1 + (n DIV 10) % 20, 'Databases', 'Statistics', 'Economics', 'Biology', 'Physics',
                              'Chemistry', 'History', 'Philosophy', 'Marketing', 'Robotics',
                              'Networks', 'Algebra', 'Calculus', 'Genetics', 'Ecology',
                              'Finance', 'Linguistics', 'Astronomy', 'Medicine', 'Law'),
              ' Volume ', n),
       1970 + n % 56, 1 + n % 12
  FROM seq WHERE n <= 5000;

INSERT INTO book_author (book_id, author_id)
SELECT n, 1 + n % 1000 FROM seq WHERE n <= 5000;

INSERT INTO book_copy (copy_id, book_id, inventory_code, shelf_location)
SELECT n, 1 + n % 5000, CONCAT('PERF-', LPAD(n, 6, '0')), CONCAT('S', n % 100)
  FROM seq WHERE n <= 10000;

-- 50,000 returned loans spread over about five years
INSERT INTO loan (copy_id, member_id, issued_by, checkout_date, due_date, return_date)
SELECT 1 + (n * 7) % 10000, 2 + (n * 13) % 2000, 1,
       TIMESTAMP(CURRENT_DATE) - INTERVAL (30 + n % 1800) DAY + INTERVAL 10 HOUR,
       CURRENT_DATE - INTERVAL (16 + n % 1800) DAY,
       TIMESTAMP(CURRENT_DATE) - INTERVAL (20 + n % 1800) DAY + INTERVAL 10 HOUR
  FROM seq;

-- 1,500 open loans on different copies; every fifth one is overdue
INSERT INTO loan (copy_id, member_id, issued_by, checkout_date, due_date)
SELECT n, 2 + n % 2000, 1,
       TIMESTAMP(CURRENT_DATE) - INTERVAL IF(n % 5 = 0, 20, 5) DAY,
       CURRENT_DATE + INTERVAL IF(n % 5 = 0, -6, 9) DAY
  FROM seq WHERE n <= 1500;

INSERT INTO reservation (book_id, member_id)
SELECT 1 + n, 2 + (n * 3) % 2000 FROM seq WHERE n <= 500;

DROP TABLE seq;
ANALYZE TABLE user_account, category, author, book, book_author, book_copy, loan, reservation;

SELECT (SELECT COUNT(*) FROM book) AS books, (SELECT COUNT(*) FROM book_copy) AS copies,
       (SELECT COUNT(*) FROM loan) AS loans,
       (SELECT COUNT(*) FROM loan WHERE return_date IS NULL) AS open_loans;
