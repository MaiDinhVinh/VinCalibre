# VinCalibre Backend

Spring Boot 4 / Java 21 REST backend for the VinCalibre library system (COMP3030). It uses Spring JDBC with
explicit parameterised SQL, MySQL stored procedures, views and triggers, Spring Security (session + BCrypt).
No frontend code is included.

## Run in 5 minutes

You need JDK 21 and MySQL 8.0.16 or newer, with MySQL running on your computer.

1. Clone the repository and open the `vincalibre` folder in IntelliJ. Wait for the Maven import to finish.
2. In `src/main/resources`, copy `application-local.properties.example` to `application-local.properties` and fill in
   `MYSQL_ROOT_PASSWORD` with your own MySQL root password. Git ignores the copy.
3. Run `VincalibreApplication` with the green arrow, or run `./mvnw spring-boot:run`.
4. Open http://localhost:8080 and sign in as `admin@vincalibre.test`, `librarian1@vincalibre.test` or
   `member@vincalibre.test`. The password is `VinCalibre@2026`.

You do not run any SQL yourself. If something is wrong, the console shows "APPLICATION FAILED TO START" with an action.

### What happens to the database at startup

`DatabaseSetup` signs in as root, runs the scripts in `src/main/resources/db`, and signs out. The app itself then
connects with three restricted accounts:

| MySQL account | Used for | Limits |
|---|---|---|
| `vincalibre_app` | Login, catalog, members, loans, reservations | Cannot change an account's role, read the audit log, or delete loans |
| `vincalibre_report` | Reports and the dashboard summary | Read-only; cannot see password hashes or phone numbers |
| `vincalibre_admin` | Staff accounts and the audit log | Only the `vincalibre` database |

`DatabaseAccountsConfig` defines the three connections. The passwords come from `application-local.properties`.

| Order | Script | When it runs |
|---|---|---|
| 1 | `schema.sql` | Only if the database is missing or every table is empty |
| 2 | `seed.sql` | Right after `schema.sql` |
| 3 | `upgrade_phone.sql` | Only if an older database lacks the phone column |
| 4 | `objects.sql` | Every start; replaces views, procedures and triggers, never rows |
| 5 | `privileges.sql` | Every start, after `objects.sql`; then sets the account passwords from your local file |

* **Your data is safe:** once any table has a row, `schema.sql` and `seed.sql` never run.
* **To start again with fresh demo data:** run `DROP DATABASE vincalibre;` in MySQL, then restart the app.
* **To run the scripts by hand:** set `DB_AUTO_SETUP=false` and run them in the order above. `objects.sql` and
  `upgrade_phone.sql` need the database name: `mysql -u root -p vincalibre < src/main/resources/db/objects.sql`.
* The scripts in `db/perf` never run automatically. See [docs/PERFORMANCE.md](docs/PERFORMANCE.md).
* Other settings, all optional: `DB_URL`, `MYSQL_ROOT_USERNAME`, `DB_USERNAME`, `DB_ADMIN_USERNAME`, `DB_REPORT_USERNAME`.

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
| Active member, member role, 5-loan limit, copy in service, active book, also for direct inserts | validation triggers `trg_loan_before_insert`, `trg_reservation_before_insert` |
| Member phone number | encrypted with `AES_ENCRYPT` (aes-256-cbc, random IV); key supplied by the app |
| Access control | roles, column-level grants and accounts in `privileges.sql`; one connection pool per account |
| Audit rows for loans, reservations, copy status | triggers in `objects.sql` (never duplicated from Java) |
| Availability and overdue queries | views `v_catalog_availability`, `v_overdue_loans` |
| Popular titles ranking | `DENSE_RANK() OVER (...)`; borrowing totals use `GROUP BY` |
| Renewal rules, ownership checks, staff/admin audit entries (suspend, role change …) | Java services |

**Audit attribution with pooling:** `AuditContextHelper` sets `@app_user_id` on the very connection that runs the
statement/procedure and clears it in `finally`, so triggers record the authenticated account and nothing leaks to the
next pooled use.

**Schema notes / limitations:** contact details are name, email and an optional encrypted phone; there is no address column.
Copy status has no ON_LOAN value; availability is derived from open loans (`availabilityStatus` in responses).
`objects.sql`, `privileges.sql` and `application-test.properties` are additions; `seed.sql` is unchanged and contains no phone numbers.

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
`ReportRepository`. Before/after plans and timings on 10,000 copies and 51,500 loans are in
[docs/PERFORMANCE.md](docs/PERFORMANCE.md). Backup/restore is `mysqldump vincalibre > backup.sql` / `mysql vincalibre < backup.sql`.
