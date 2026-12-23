-- =============================================================================
-- VinCalibre - database schema (MySQL 8.0.16+ / InnoDB)
-- Source: VinCalibre_ERD.drawio (9 tables).
--
-- Re-runnable: drops and recreates the `vincalibre` database. ALL DATA IS LOST.
-- Run:   mysql -u root -p < db/schema.sql
-- Then:  mysql -u root -p < db/seed.sql
--
-- FKs use the default ON UPDATE RESTRICT: surrogate ids never change, and MySQL
-- forbids cascading FKs on columns that feed the generated columns in loan and
-- reservation.
--
-- Naming: tables use snake_case (ERD `BookCopy` -> `book_copy`) so the script
-- behaves the same on Windows/macOS (lower_case_table_names=1/2) and Linux (=0).
--
-- Business rules from the ERD note and where they are enforced here:
--   * <=1 open Loan per copy           -> UNIQUE on generated column loan.open_copy_id
--   * <=1 PENDING Reservation per (book, member)
--                                      -> UNIQUE on generated column reservation.pending_key
--   * renewal_count <= 1               -> CHECK chk_loan_renewal
--   * <=5 open Loans per member        -> NOT expressible as a table constraint;
--                                         left to sp_checkout_book (later script).
--   * "On loan" is derived: a copy is on loan when it has a loan with
--     return_date IS NULL; available = copy_status 'IN_SERVICE' and no open loan.
-- =============================================================================

DROP DATABASE IF EXISTS vincalibre;
CREATE DATABASE vincalibre
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;
USE vincalibre;

-- -----------------------------------------------------------------------------
-- user_account: members and staff
-- -----------------------------------------------------------------------------
CREATE TABLE user_account (
  account_id      INT           NOT NULL AUTO_INCREMENT,
  full_name       VARCHAR(150)  NOT NULL,
  email           VARCHAR(255)  NOT NULL,
  password_hash   CHAR(60)      NOT NULL,              -- BCrypt ($2a$/$2b$/$2y$, 60 chars)
  phone_encrypted VARBINARY(64) NULL,                  -- 16-byte random IV + AES_ENCRYPT (aes-256-cbc); key lives in the app
  role            ENUM('ADMIN','LIBRARIAN','MEMBER') NOT NULL DEFAULT 'MEMBER',
  account_status  ENUM('ACTIVE','SUSPENDED','INACTIVE') NOT NULL DEFAULT 'ACTIVE',
  membership_date DATE          NOT NULL DEFAULT (CURRENT_DATE),
  CONSTRAINT pk_user_account PRIMARY KEY (account_id),
  CONSTRAINT uk_user_account_email UNIQUE (email),
  CONSTRAINT chk_user_account_email CHECK (email LIKE '_%@_%._%'),
  CONSTRAINT chk_user_account_name  CHECK (CHAR_LENGTH(TRIM(full_name)) > 0),
  CONSTRAINT chk_user_account_hash  CHECK (password_hash REGEXP '^\\$2[aby]\\$[0-9]{2}\\$.{53}$'),
  INDEX idx_user_account_role_status (role, account_status),
  INDEX idx_user_account_full_name (full_name)
) ENGINE=InnoDB;

-- -----------------------------------------------------------------------------
-- category
-- -----------------------------------------------------------------------------
CREATE TABLE category (
  category_id INT          NOT NULL AUTO_INCREMENT,
  name        VARCHAR(100) NOT NULL,
  description TEXT         NULL,
  CONSTRAINT pk_category PRIMARY KEY (category_id),
  CONSTRAINT uk_category_name UNIQUE (name),
  CONSTRAINT chk_category_name CHECK (CHAR_LENGTH(TRIM(name)) > 0)
) ENGINE=InnoDB;

-- -----------------------------------------------------------------------------
-- author
-- -----------------------------------------------------------------------------
CREATE TABLE author (
  author_id   INT          NOT NULL AUTO_INCREMENT,
  author_name VARCHAR(150) NOT NULL,
  CONSTRAINT pk_author PRIMARY KEY (author_id),
  CONSTRAINT chk_author_name CHECK (CHAR_LENGTH(TRIM(author_name)) > 0),
  INDEX idx_author_name (author_name)                 -- search by author
) ENGINE=InnoDB;

-- -----------------------------------------------------------------------------
-- book: a title / edition
-- -----------------------------------------------------------------------------
CREATE TABLE book (
  book_id          INT          NOT NULL AUTO_INCREMENT,
  isbn             VARCHAR(17)  NULL,                  -- ISBN-10/13, digits + optional hyphens; NULL allowed
  title            VARCHAR(255) NOT NULL,
  publication_year SMALLINT     NULL,                  -- guess: NULL allowed for undated works
  category_id      INT          NOT NULL,
  is_active        BOOLEAN      NOT NULL DEFAULT TRUE,
  CONSTRAINT pk_book PRIMARY KEY (book_id),
  CONSTRAINT uk_book_isbn UNIQUE (isbn),               -- multiple NULLs are allowed by UNIQUE
  CONSTRAINT fk_book_category FOREIGN KEY (category_id)
    REFERENCES category (category_id) ON DELETE RESTRICT,
  CONSTRAINT chk_book_isbn  CHECK (isbn IS NULL OR isbn REGEXP '^[0-9][0-9-]{8,15}[0-9Xx]$'),
  CONSTRAINT chk_book_year  CHECK (publication_year IS NULL OR publication_year BETWEEN 1000 AND 2100),
  CONSTRAINT chk_book_title CHECK (CHAR_LENGTH(TRIM(title)) > 0),
  INDEX idx_book_title (title),
  INDEX idx_book_category_active (category_id, is_active),
  FULLTEXT INDEX ftx_book_title (title)               -- catalog keyword search
) ENGINE=InnoDB;

-- -----------------------------------------------------------------------------
-- book_author: M:N between book and author
-- -----------------------------------------------------------------------------
CREATE TABLE book_author (
  book_id   INT NOT NULL,
  author_id INT NOT NULL,
  CONSTRAINT pk_book_author PRIMARY KEY (book_id, author_id),
  CONSTRAINT fk_book_author_book FOREIGN KEY (book_id)
    REFERENCES book (book_id) ON DELETE CASCADE,
  CONSTRAINT fk_book_author_author FOREIGN KEY (author_id)
    REFERENCES author (author_id) ON DELETE RESTRICT,
  INDEX idx_book_author_author (author_id)            -- "books by author" lookups
) ENGINE=InnoDB;

-- -----------------------------------------------------------------------------
-- book_copy: one physical item
-- -----------------------------------------------------------------------------
CREATE TABLE book_copy (
  copy_id        INT         NOT NULL AUTO_INCREMENT,
  book_id        INT         NOT NULL,
  inventory_code VARCHAR(30) NOT NULL,
  shelf_location VARCHAR(50) NULL,
  copy_status    ENUM('IN_SERVICE','LOST','WITHDRAWN') NOT NULL DEFAULT 'IN_SERVICE',
  CONSTRAINT pk_book_copy PRIMARY KEY (copy_id),
  CONSTRAINT uk_book_copy_inventory_code UNIQUE (inventory_code),
  CONSTRAINT fk_book_copy_book FOREIGN KEY (book_id)
    REFERENCES book (book_id) ON DELETE RESTRICT,
  CONSTRAINT chk_book_copy_code CHECK (CHAR_LENGTH(TRIM(inventory_code)) > 0),
  INDEX idx_book_copy_book_status (book_id, copy_status) -- available-copy counts per book
) ENGINE=InnoDB;

-- -----------------------------------------------------------------------------
-- loan: one borrowing transaction
-- -----------------------------------------------------------------------------
CREATE TABLE loan (
  loan_id       INT      NOT NULL AUTO_INCREMENT,
  copy_id       INT      NOT NULL,
  member_id     INT      NOT NULL,
  issued_by     INT      NOT NULL,
  checkout_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  due_date      DATE     NOT NULL,
  return_date   DATETIME NULL,
  renewal_count TINYINT  NOT NULL DEFAULT 0,
  -- Generated helper column that is copy_id while the loan is open and
  -- NULL once returned. Its UNIQUE index guarantees <=1 open loan per copy,
  -- even under concurrent checkouts.
  open_copy_id  INT GENERATED ALWAYS AS (IF(return_date IS NULL, copy_id, NULL)) STORED,
  CONSTRAINT pk_loan PRIMARY KEY (loan_id),
  CONSTRAINT uk_loan_open_copy UNIQUE (open_copy_id),
  CONSTRAINT fk_loan_copy FOREIGN KEY (copy_id)
    REFERENCES book_copy (copy_id) ON DELETE RESTRICT,
  CONSTRAINT fk_loan_member FOREIGN KEY (member_id)
    REFERENCES user_account (account_id) ON DELETE RESTRICT,
  CONSTRAINT fk_loan_issued_by FOREIGN KEY (issued_by)
    REFERENCES user_account (account_id) ON DELETE RESTRICT,
  CONSTRAINT chk_loan_renewal  CHECK (renewal_count BETWEEN 0 AND 1),
  CONSTRAINT chk_loan_due      CHECK (due_date >= DATE(checkout_date)),
  CONSTRAINT chk_loan_return   CHECK (return_date IS NULL OR return_date >= checkout_date),
  INDEX idx_loan_copy (copy_id),                       -- loan history per copy
  INDEX idx_loan_member_open (member_id, return_date), -- open loans / history per member
  INDEX idx_loan_issued_by (issued_by),
  INDEX idx_loan_open_due (return_date, due_date),     -- overdue report
  INDEX idx_loan_checkout_date (checkout_date)         -- daily/monthly/annual totals
) ENGINE=InnoDB;

-- -----------------------------------------------------------------------------
-- reservation: title-level hold
-- -----------------------------------------------------------------------------
CREATE TABLE reservation (
  reservation_id INT      NOT NULL AUTO_INCREMENT,
  book_id        INT      NOT NULL,
  member_id      INT      NOT NULL,
  created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  status         ENUM('PENDING','FULFILLED','CANCELLED') NOT NULL DEFAULT 'PENDING',
  fulfilled_at   DATETIME NULL,
  -- Generated helper column: 'book_id:member_id' while PENDING, NULL otherwise.
  -- UNIQUE index => <=1 PENDING reservation per (book, member).
  pending_key    VARCHAR(23) GENERATED ALWAYS AS
                   (IF(status = 'PENDING', CONCAT(book_id, ':', member_id), NULL)) STORED,
  CONSTRAINT pk_reservation PRIMARY KEY (reservation_id),
  CONSTRAINT uk_reservation_pending UNIQUE (pending_key),
  CONSTRAINT fk_reservation_book FOREIGN KEY (book_id)
    REFERENCES book (book_id) ON DELETE RESTRICT,
  CONSTRAINT fk_reservation_member FOREIGN KEY (member_id)
    REFERENCES user_account (account_id) ON DELETE RESTRICT,
  -- fulfilled_at is set exactly when status = FULFILLED
  CONSTRAINT chk_reservation_fulfilled CHECK (
    (status = 'FULFILLED' AND fulfilled_at IS NOT NULL AND fulfilled_at >= created_at)
    OR (status <> 'FULFILLED' AND fulfilled_at IS NULL)),
  INDEX idx_reservation_queue (book_id, status, created_at), -- FIFO queue per title
  INDEX idx_reservation_member (member_id, status)
) ENGINE=InnoDB;

-- -----------------------------------------------------------------------------
-- audit_log
-- -----------------------------------------------------------------------------
CREATE TABLE audit_log (
  audit_id       BIGINT      NOT NULL AUTO_INCREMENT,
  actor_id       INT         NULL,                     -- NULL = system action; set from @app_user_id
  action         VARCHAR(30) NOT NULL,
  entity_name    VARCHAR(30) NOT NULL,
  record_id      INT         NOT NULL,
  change_details JSON        NULL,
  created_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT pk_audit_log PRIMARY KEY (audit_id),
  CONSTRAINT fk_audit_log_actor FOREIGN KEY (actor_id)
    REFERENCES user_account (account_id) ON DELETE SET NULL,
  INDEX idx_audit_log_entity (entity_name, record_id),
  INDEX idx_audit_log_actor (actor_id),
  INDEX idx_audit_log_created (created_at)
) ENGINE=InnoDB;
