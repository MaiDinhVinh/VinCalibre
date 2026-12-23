-- =============================================================================
-- VinCalibre - Database Views, Stored Procedures, Validation and Audit Triggers
-- Target: MySQL 8.0.16+ / InnoDB
--
-- Load AFTER schema.sql (and seed.sql, so seed inserts do not duplicate audit_log):
--     mysql -u root -p vincalibre < src/main/resources/db/objects.sql
--
-- Re-runnable and database-agnostic (works on both `vincalibre` and `vincalibre_test`).
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. VIEWS
-- -----------------------------------------------------------------------------

DROP VIEW IF EXISTS v_catalog_availability;
CREATE VIEW v_catalog_availability AS
SELECT
    b.book_id,
    b.isbn,
    b.title,
    b.publication_year,
    b.category_id,
    c.name AS category_name,
    b.is_active,
    COUNT(bc.copy_id) AS total_copies,
    COALESCE(SUM(CASE WHEN bc.copy_status = 'IN_SERVICE' THEN 1 ELSE 0 END), 0) AS in_service_copies,
    COALESCE(SUM(CASE WHEN bc.copy_status = 'IN_SERVICE' AND ol.loan_id IS NOT NULL THEN 1 ELSE 0 END), 0) AS on_loan_copies,
    COALESCE(SUM(CASE WHEN bc.copy_status = 'IN_SERVICE' AND ol.loan_id IS NULL THEN 1 ELSE 0 END), 0) AS available_copies,
    (SELECT COUNT(*) FROM reservation r WHERE r.book_id = b.book_id AND r.status = 'PENDING') AS pending_reservations
FROM book b
JOIN category c ON c.category_id = b.category_id
LEFT JOIN book_copy bc ON bc.book_id = b.book_id
-- open_copy_id is copy_id while a loan is open and NULL once returned, and it is UNIQUE, so this
-- reads at most one row per copy instead of the copy's whole loan history (see docs/PERFORMANCE.md).
LEFT JOIN loan ol ON ol.open_copy_id = bc.copy_id
GROUP BY b.book_id, b.isbn, b.title, b.publication_year, b.category_id, c.name, b.is_active;

DROP VIEW IF EXISTS v_overdue_loans;
CREATE VIEW v_overdue_loans AS
SELECT
    l.loan_id,
    l.copy_id,
    bc.inventory_code,
    b.book_id,
    b.title AS book_title,
    l.member_id,
    m.full_name AS member_name,
    m.email AS member_email,
    l.issued_by,
    l.checkout_date,
    l.due_date,
    l.renewal_count,
    DATEDIFF(CURRENT_DATE, l.due_date) AS days_overdue
FROM loan l
JOIN book_copy bc ON bc.copy_id = l.copy_id
JOIN book b ON b.book_id = bc.book_id
JOIN user_account m ON m.account_id = l.member_id
WHERE l.return_date IS NULL
  AND l.due_date < CURRENT_DATE;

-- -----------------------------------------------------------------------------
-- 2. STORED PROCEDURES
-- -----------------------------------------------------------------------------

DROP PROCEDURE IF EXISTS sp_checkout_book;
DROP PROCEDURE IF EXISTS sp_return_book;

DELIMITER $$

CREATE PROCEDURE sp_checkout_book(
    IN  p_copy_id   INT,
    IN  p_member_id INT,
    IN  p_issued_by INT,
    OUT p_loan_id   INT
)
BEGIN
    DECLARE v_member_role       VARCHAR(20);
    DECLARE v_member_status     VARCHAR(20);
    DECLARE v_issuer_role       VARCHAR(20);
    DECLARE v_issuer_status     VARCHAR(20);
    DECLARE v_active_loans      INT DEFAULT 0;
    DECLARE v_overdue_loans     INT DEFAULT 0;
    DECLARE v_book_id           INT;
    DECLARE v_copy_status       VARCHAR(20);
    DECLARE v_book_active       BOOLEAN;
    DECLARE v_open_copy_loans   INT DEFAULT 0;
    DECLARE v_available_copies  INT DEFAULT 0;
    DECLARE v_pending_count     INT DEFAULT 0;
    DECLARE v_member_res_id     INT DEFAULT NULL;
    DECLARE v_member_res_time   DATETIME DEFAULT NULL;
    DECLARE v_ahead_count       INT DEFAULT 0;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    SET p_loan_id = NULL;

    START TRANSACTION;

    -- 1. Lock and validate member account
    SELECT role, account_status
      INTO v_member_role, v_member_status
      FROM user_account
     WHERE account_id = p_member_id
     FOR UPDATE;

    IF v_member_role IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'MEMBER_NOT_FOUND';
    END IF;
    IF v_member_role <> 'MEMBER' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'ACCOUNT_NOT_A_MEMBER';
    END IF;
    IF v_member_status <> 'ACTIVE' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'MEMBER_NOT_ACTIVE';
    END IF;

    -- 2. Validate issuing staff account
    SELECT role, account_status
      INTO v_issuer_role, v_issuer_status
      FROM user_account
     WHERE account_id = p_issued_by;

    IF v_issuer_role IS NULL OR v_issuer_status <> 'ACTIVE' OR v_issuer_role NOT IN ('ADMIN', 'LIBRARIAN') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'INVALID_ISSUING_STAFF';
    END IF;

    -- 3. Enforce max 5 active loans per member
    SELECT COUNT(*)
      INTO v_active_loans
      FROM loan
     WHERE member_id = p_member_id
       AND return_date IS NULL;

    IF v_active_loans >= 5 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'MAX_ACTIVE_LOANS_REACHED';
    END IF;

    -- 4. Reject members with overdue loans
    SELECT COUNT(*)
      INTO v_overdue_loans
      FROM loan
     WHERE member_id = p_member_id
       AND return_date IS NULL
       AND due_date < CURRENT_DATE;

    IF v_overdue_loans > 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'MEMBER_HAS_OVERDUE_LOANS';
    END IF;

    -- 5. Lock and validate physical copy and its book
    SELECT bc.book_id, bc.copy_status, b.is_active
      INTO v_book_id, v_copy_status, v_book_active
      FROM book_copy bc
      JOIN book b ON b.book_id = bc.book_id
     WHERE bc.copy_id = p_copy_id
     FOR UPDATE;

    IF v_book_id IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'COPY_NOT_FOUND';
    END IF;
    IF NOT v_book_active THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'BOOK_INACTIVE';
    END IF;
    IF v_copy_status <> 'IN_SERVICE' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'COPY_NOT_IN_SERVICE';
    END IF;

    -- 6. Ensure physical copy has no active loan
    SELECT COUNT(*)
      INTO v_open_copy_loans
      FROM loan
     WHERE copy_id = p_copy_id
       AND return_date IS NULL;

    IF v_open_copy_loans > 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'COPY_ALREADY_ON_LOAN';
    END IF;

    -- 7. Enforce FIFO reservation priority on the book
    -- Lock pending reservations for this title to serialize fulfillment
    SELECT COUNT(*)
      INTO v_pending_count
      FROM reservation
     WHERE book_id = v_book_id
       AND status = 'PENDING'
     FOR UPDATE;

    IF v_pending_count > 0 THEN
        SELECT COUNT(*)
          INTO v_available_copies
          FROM book_copy bc
          LEFT JOIN loan ol ON ol.copy_id = bc.copy_id AND ol.return_date IS NULL
         WHERE bc.book_id = v_book_id
           AND bc.copy_status = 'IN_SERVICE'
           AND ol.loan_id IS NULL;

        SELECT reservation_id, created_at
          INTO v_member_res_id, v_member_res_time
          FROM reservation
         WHERE book_id = v_book_id
           AND member_id = p_member_id
           AND status = 'PENDING'
         LIMIT 1;

        IF v_member_res_id IS NOT NULL THEN
            SELECT COUNT(*)
              INTO v_ahead_count
              FROM reservation
             WHERE book_id = v_book_id
               AND status = 'PENDING'
               AND (created_at < v_member_res_time
                    OR (created_at = v_member_res_time AND reservation_id < v_member_res_id));

            IF v_ahead_count >= v_available_copies THEN
                SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'RESERVATION_QUEUE_PRIORITY';
            END IF;

            UPDATE reservation
               SET status = 'FULFILLED',
                   fulfilled_at = NOW()
             WHERE reservation_id = v_member_res_id;
        ELSE
            IF v_pending_count >= v_available_copies THEN
                SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'RESERVED_FOR_ANOTHER_MEMBER';
            END IF;
        END IF;
    END IF;

    -- 8. Insert the loan (14-day standard borrowing period)
    INSERT INTO loan (copy_id, member_id, issued_by, checkout_date, due_date, renewal_count)
    VALUES (p_copy_id, p_member_id, p_issued_by, NOW(), DATE_ADD(CURRENT_DATE, INTERVAL 14 DAY), 0);

    SET p_loan_id = LAST_INSERT_ID();

    COMMIT;
END$$

CREATE PROCEDURE sp_return_book(
    IN  p_loan_id                 INT,
    OUT p_has_pending_reservation BOOLEAN,
    OUT p_next_member_id          INT
)
BEGIN
    DECLARE v_copy_id     INT;
    DECLARE v_book_id     INT;
    DECLARE v_return_date DATETIME;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    SET p_has_pending_reservation = FALSE;
    SET p_next_member_id = NULL;

    START TRANSACTION;

    SELECT copy_id, return_date
      INTO v_copy_id, v_return_date
      FROM loan
     WHERE loan_id = p_loan_id
     FOR UPDATE;

    IF v_copy_id IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'LOAN_NOT_FOUND';
    END IF;

    IF v_return_date IS NOT NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'LOAN_ALREADY_RETURNED';
    END IF;

    UPDATE loan
       SET return_date = NOW()
     WHERE loan_id = p_loan_id;

    SELECT book_id
      INTO v_book_id
      FROM book_copy
     WHERE copy_id = v_copy_id;

    SELECT member_id
      INTO p_next_member_id
      FROM reservation
     WHERE book_id = v_book_id
       AND status = 'PENDING'
     ORDER BY created_at ASC, reservation_id ASC
     LIMIT 1;

    IF p_next_member_id IS NOT NULL THEN
        SET p_has_pending_reservation = TRUE;
    END IF;

    COMMIT;
END$$

-- -----------------------------------------------------------------------------
-- 3. VALIDATION TRIGGERS
--    Second line of defence: these rules hold even for an INSERT that bypasses the
--    procedures and the Java services. Closed (historical) rows are not checked.
--    Error codes are the same ones the procedures use.
-- -----------------------------------------------------------------------------

DROP TRIGGER IF EXISTS trg_loan_before_insert$$
CREATE TRIGGER trg_loan_before_insert
BEFORE INSERT ON loan
FOR EACH ROW
BEGIN
    DECLARE v_role        VARCHAR(20);
    DECLARE v_status      VARCHAR(20);
    DECLARE v_copy_status VARCHAR(20);
    DECLARE v_open_loans  INT DEFAULT 0;

    IF NEW.return_date IS NULL THEN
        SELECT role, account_status INTO v_role, v_status
          FROM user_account WHERE account_id = NEW.member_id;

        -- Unknown ids leave these variables NULL and are rejected by the foreign keys.
        IF v_role <> 'MEMBER' THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'ACCOUNT_NOT_A_MEMBER';
        END IF;
        IF v_status <> 'ACTIVE' THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'MEMBER_NOT_ACTIVE';
        END IF;

        SELECT COUNT(*) INTO v_open_loans
          FROM loan WHERE member_id = NEW.member_id AND return_date IS NULL;
        IF v_open_loans >= 5 THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'MAX_ACTIVE_LOANS_REACHED';
        END IF;

        SELECT copy_status INTO v_copy_status
          FROM book_copy WHERE copy_id = NEW.copy_id;
        IF v_copy_status <> 'IN_SERVICE' THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'COPY_NOT_IN_SERVICE';
        END IF;
    END IF;
END$$

DROP TRIGGER IF EXISTS trg_reservation_before_insert$$
CREATE TRIGGER trg_reservation_before_insert
BEFORE INSERT ON reservation
FOR EACH ROW
BEGIN
    DECLARE v_role        VARCHAR(20);
    DECLARE v_status      VARCHAR(20);
    DECLARE v_book_active BOOLEAN;

    IF NEW.status = 'PENDING' THEN
        SELECT role, account_status INTO v_role, v_status
          FROM user_account WHERE account_id = NEW.member_id;
        IF v_role <> 'MEMBER' THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'ACCOUNT_NOT_A_MEMBER';
        END IF;
        IF v_status <> 'ACTIVE' THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'MEMBER_NOT_ACTIVE';
        END IF;

        SELECT is_active INTO v_book_active
          FROM book WHERE book_id = NEW.book_id;
        IF NOT v_book_active THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'BOOK_INACTIVE';
        END IF;
    END IF;
END$$

-- -----------------------------------------------------------------------------
-- 4. AUDIT TRIGGERS
--    Uses session variable @app_user_id set by the application on the active
--    JDBC connection so actions remain attributable under connection pooling.
-- -----------------------------------------------------------------------------

DROP TRIGGER IF EXISTS trg_loan_after_insert$$
CREATE TRIGGER trg_loan_after_insert
AFTER INSERT ON loan
FOR EACH ROW
BEGIN
    INSERT INTO audit_log (actor_id, action, entity_name, record_id, change_details)
    VALUES (
        COALESCE(@app_user_id, NEW.issued_by),
        'CHECKOUT',
        'loan',
        NEW.loan_id,
        JSON_OBJECT(
            'copy_id', NEW.copy_id,
            'member_id', NEW.member_id,
            'due_date', DATE_FORMAT(NEW.due_date, '%Y-%m-%d')
        )
    );
END$$

DROP TRIGGER IF EXISTS trg_loan_after_update$$
CREATE TRIGGER trg_loan_after_update
AFTER UPDATE ON loan
FOR EACH ROW
BEGIN
    IF OLD.return_date IS NULL AND NEW.return_date IS NOT NULL THEN
        INSERT INTO audit_log (actor_id, action, entity_name, record_id, change_details)
        VALUES (
            @app_user_id,
            'RETURN',
            'loan',
            NEW.loan_id,
            JSON_OBJECT(
                'copy_id', NEW.copy_id,
                'late', DATE(NEW.return_date) > NEW.due_date
            )
        );
    END IF;

    IF NEW.renewal_count > OLD.renewal_count THEN
        INSERT INTO audit_log (actor_id, action, entity_name, record_id, change_details)
        VALUES (
            @app_user_id,
            'RENEW',
            'loan',
            NEW.loan_id,
            JSON_OBJECT(
                'new_due_date', DATE_FORMAT(NEW.due_date, '%Y-%m-%d')
            )
        );
    END IF;
END$$

DROP TRIGGER IF EXISTS trg_book_copy_after_update$$
CREATE TRIGGER trg_book_copy_after_update
AFTER UPDATE ON book_copy
FOR EACH ROW
BEGIN
    IF OLD.copy_status <> NEW.copy_status THEN
        INSERT INTO audit_log (actor_id, action, entity_name, record_id, change_details)
        VALUES (
            @app_user_id,
            'STATUS_CHANGE',
            'book_copy',
            NEW.copy_id,
            JSON_OBJECT(
                'from', OLD.copy_status,
                'to', NEW.copy_status
            )
        );
    END IF;
END$$

DROP TRIGGER IF EXISTS trg_reservation_after_insert$$
CREATE TRIGGER trg_reservation_after_insert
AFTER INSERT ON reservation
FOR EACH ROW
BEGIN
    INSERT INTO audit_log (actor_id, action, entity_name, record_id, change_details)
    VALUES (
        COALESCE(@app_user_id, NEW.member_id),
        'RESERVE',
        'reservation',
        NEW.reservation_id,
        JSON_OBJECT('book_id', NEW.book_id)
    );
END$$

DROP TRIGGER IF EXISTS trg_reservation_after_update$$
CREATE TRIGGER trg_reservation_after_update
AFTER UPDATE ON reservation
FOR EACH ROW
BEGIN
    IF OLD.status = 'PENDING' AND NEW.status = 'FULFILLED' THEN
        INSERT INTO audit_log (actor_id, action, entity_name, record_id, change_details)
        VALUES (
            @app_user_id,
            'FULFILL',
            'reservation',
            NEW.reservation_id,
            JSON_OBJECT('book_id', NEW.book_id)
        );
    ELSEIF OLD.status = 'PENDING' AND NEW.status = 'CANCELLED' THEN
        INSERT INTO audit_log (actor_id, action, entity_name, record_id, change_details)
        VALUES (
            COALESCE(@app_user_id, NEW.member_id),
            'CANCEL',
            'reservation',
            NEW.reservation_id,
            JSON_OBJECT('book_id', NEW.book_id)
        );
    END IF;
END$$

DELIMITER ;
