# VinCalibre Backend

Spring Boot 4 / Java 21 REST backend for the VinCalibre library system (COMP3030). It uses Spring JDBC with
explicit parameterised SQL, MySQL stored procedures, views and triggers, Spring Security (session + BCrypt).
No frontend code is included.

## Setup

1. MySQL 8.0.16+ running locally. Load the database (in this order):
   ```
   mysql -u root -p < src/main/resources/db/schema.sql      # DROPS and recreates `vincalibre`
   mysql -u root -p < src/main/resources/db/seed.sql
   mysql -u root -p < src/main/resources/db/objects.sql     # views, sp_checkout_book, sp_return_book, audit triggers
   mysql -u root -p < src/main/resources/db/privileges.sql  # optional: least-privilege accounts (edit passwords first)
   ```
   `objects.sql` must be loaded after `seed.sql` (the seed already contains its own audit rows).
2. Configure credentials via environment variables (nothing is hardcoded):
   `DB_URL` (default `jdbc:mysql://localhost:3306/vincalibre?...`), `DB_USERNAME` (default `root`), `DB_PASSWORD`.
   Alternatively create a git-ignored `src/main/resources/application-local.properties`.
3. Run: `./mvnw spring-boot:run` (needs JDK 21+). Demo login: `admin@vincalibre.test`, `librarian1@vincalibre.test`,
   `member@vincalibre.test`, password `VinCalibre@2026`.

## Tests

* Unit tests (`src/test/.../unit`) need no database: `./mvnw test`.
* Integration tests need a dedicated MySQL database. They run only when `TEST_DB_ENABLED=true`, and refuse any
  database whose name does not end in `_test`. They re-create schema + seed + objects in `vincalibre_test`:
  ```
  set TEST_DB_ENABLED=true
  set TEST_DB_USERNAME=root
  set TEST_DB_PASSWORD=<password>
  ./mvnw test
  ```
  They cover connectivity, catalog CRUD/search, checkout/return/renew, all circulation rules, reservation priority,
  concurrent checkout, audit attribution, authentication and role authorisation.

## Architecture

`controller` (thin REST) → `service` (rules, transactions) → `repository` (Spring JDBC `NamedParameterJdbcTemplate`),
plus `model`, `dto` (records with Bean Validation), `security`, `exception` (`@RestControllerAdvice`), `config`.

### What lives in MySQL vs Java
| Concern | Where |
|---|---|
| ≤1 open loan per copy, ≤1 pending reservation per (book, member), renewal ≤ 1 | table constraints (generated-column unique indexes, CHECK) |
| Checkout rules (5 loans, suspended, overdue, copy status, reservation FIFO, 14-day due date) | `sp_checkout_book` (row locks with `SELECT … FOR UPDATE`, one transaction) |
| Return + next-in-queue lookup | `sp_return_book` |
| Audit rows for loans, reservations, copy status | triggers in `objects.sql` (never duplicated from Java) |
| Availability and overdue queries | views `v_catalog_availability`, `v_overdue_loans` |
| Popular titles ranking | `DENSE_RANK() OVER (...)`; borrowing totals use `GROUP BY` |
| Renewal rules, ownership checks, staff/admin audit entries (suspend, role change …) | Java services |

**Audit attribution with pooling:** `AuditContextHelper` sets `@app_user_id` on the very connection that runs the
statement/procedure and clears it in `finally`, so triggers record the authenticated account and nothing leaks to the
next pooled use.

**Schema notes / limitations:** `user_account` has no phone/address column, so "contact details" are name + email.
Copy status has no ON_LOAN value; availability is derived from open loans (`availabilityStatus` in responses).
`objects.sql`, `privileges.sql` and `application-test.properties` are additions; `schema.sql`/`seed.sql` are unchanged.

## API (JSON; errors: `{timestamp,status,error,message,path,fieldErrors?}`; 400 validation, 401 not signed in, 403 forbidden, 404 missing, 409 conflict/business rule)

| Method & URL | Role | Notes |
|---|---|---|
| POST `/api/auth/login` | public | `{email,password}` → profile (session cookie) |
| POST `/api/auth/logout` | any | 204 |
| GET `/api/auth/me` | any | profile |
| GET `/api/books` | any | `q` (title/author/ISBN), `categoryId`, `availableOnly`, `includeInactive` (staff), `sortBy` (title, publicationYear, availableCopies), `sortDir`, `page`, `size` |
| GET `/api/books/{id}` · `/api/books/{id}/copies` | any | detail with available copy count |
| GET `/api/books/{id}/reservations` | staff | FIFO queue |
| POST/PUT/DELETE `/api/books[/{id}]` | staff | body `{isbn,title,publicationYear,categoryId,active,authorIds[]}`; delete → 409 if referenced (set `active=false`) |
| GET/POST/PUT/DELETE `/api/authors[/{id}]`, `/api/categories[/{id}]` | read any, write staff | 409 if referenced |
| GET/POST `/api/copies`, GET/PUT `/api/copies/{id}`, PATCH `/api/copies/{id}/status` | staff | filters `bookId,inventoryCode,copyStatus,availableOnly`; cannot withdraw a copy on loan |
| GET `/api/members`, POST `/api/members`, PUT `/api/members/{id}`, PATCH `/api/members/{id}/status` | staff | register/update/activate/suspend/deactivate |
| GET `/api/members/{id}` · `/api/members/{id}/loans` | staff or the member themself | history, `activeOnly` |
| GET `/api/loans`, `/api/loans/overdue` | staff | `status=ACTIVE|RETURNED|OVERDUE`, `memberId`, `copyId` |
| GET `/api/loans/my` | member | own loans |
| GET `/api/loans/{id}` | staff or owner | |
| POST `/api/loans/checkout` | staff | `{copyId,memberId}` → 201 (via `sp_checkout_book`) |
| POST `/api/loans/{id}/return` | staff | via `sp_return_book`; reports pending reservation |
| POST `/api/loans/{id}/renew` | staff or owner | +14 days once; not if overdue or another member reserved the title |
| POST `/api/reservations` | member (self) / staff (`memberId`) | `{bookId}` → 201 |
| POST `/api/reservations/{id}/cancel` | owner or staff | pending only |
| GET `/api/reservations/my` · `/api/reservations` | member · staff | filters `bookId,memberId,status` |
| GET `/api/reports/summary`, `/popular-books`, `/borrowing-stats?granularity=DAILY|MONTHLY|ANNUAL`, `/reservations`, `/overdue` | staff | `from`,`to` (ISO dates) |
| GET `/api/reports/{popular-books|borrowing-stats|overdue|reservations}/export` | staff | CSV download |
| GET/POST `/api/admin/users`, PUT `/api/admin/users/{id}`, PATCH `/api/admin/users/{id}/status` | admin | staff accounts and roles |
| GET `/api/admin/audit-logs` | admin | `actorId,action,entityName,recordId,from,to`, paginated |

"staff" = ADMIN or LIBRARIAN; `/api/admin/**` is ADMIN only. Identity and role always come from the server-side session,
never from request data.

## Non-functional notes
Performance indexes already exist in `schema.sql`; compare plans with `EXPLAIN` on the queries in `BookRepository` and
`ReportRepository`. The README's encryption-function demo and the 10,000-copy performance dataset are not part of this
backend code. Backup/restore is `mysqldump vincalibre > backup.sql` / `mysql vincalibre < backup.sql`.
