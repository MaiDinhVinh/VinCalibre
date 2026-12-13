# VinCalibre

A web-based library management system for COMP3030: Database and Database Management System, Fall 2026.

## Project Overview

VinCalibre aims to help a small academic library manage its book collection, physical copies, members, and borrowing activities in one place. It addresses common problems with manual record keeping, including inaccurate availability information, missing loan histories, and time-consuming reporting.

Members will be able to search the catalog, check availability, place reservations, and review their borrowing records. Librarians will manage books, members, loans, and returns, while administrators will manage access and review system activity. MySQL will store all relational data and enforce database constraints; a Java Spring Boot application will provide the business workflows and web interface.

**Project status:** Planning and requirements definition. The features, schema, technology choices beyond MySQL and Spring Boot, and role assignments below describe the proposed implementation.

## Scope and User Roles

The initial release will support a single library branch and physical books. A book record represents a title or edition, while a book copy represents an individual item that can be borrowed.

| Role | Planned responsibilities |
| --- | --- |
| Administrator | Manage staff accounts and access roles, review audit records, and access library reports. |
| Librarian | Maintain the catalog and member records, issue and return books, and manage reservations. |
| Member | Search the catalog, view personal loans and borrowing history, and place or cancel personal reservations. |

Online payments, e-book delivery, interlibrary lending, multi-branch operations, and external notification services are outside the initial scope.

## Functional Requirements

| No. | Requirement | Expected behavior |
| --- | --- | --- |
| 1 | Authentication and authorization | Users can sign in and sign out. The application restricts actions by role and ensures members can access only their own private records. Administrators can create, deactivate, and assign roles to staff accounts. |
| 2 | Catalog management | Librarians can create, update, search, and remove unreferenced book, author, and category records. Books include title, ISBN where available, publication year, authors, and category. Records referenced by loan history are retained and can be marked inactive. |
| 3 | Physical copy management | Librarians can register individual copies with unique inventory codes, update shelf locations, and mark copies as available, on loan, lost, or withdrawn. Availability is derived from copy and circulation records. |
| 4 | Member management | Librarians can register members, update contact details, search member records, and activate or suspend borrowing privileges. Historical borrowing records remain available when a membership is deactivated. |
| 5 | Catalog search and discovery | Users can search by title, author, or ISBN, filter by category and availability, and sort paginated results. A book detail page shows its bibliographic information and available copy count. |
| 6 | Loan checkout | Librarians can issue an eligible copy to an active member. The system checks availability, borrowing limits, overdue loans, and reservation priority, then records checkout and due dates in one transaction. |
| 7 | Returns and renewals | Librarians can record a return and renew an eligible active loan once. The system identifies overdue items, preserves loan history, and rejects a renewal when another member has a pending reservation for that title. |
| 8 | Reservations | Members can reserve a title when no copy is available and cancel their own pending reservations. Librarians can view the queue and fulfill a reservation during checkout. Pending reservations are ordered by creation time. |
| 9 | Analytics and reporting | Staff can view active loans, overdue items, available copies, and popular titles. Reports support date filters, daily, monthly, and annual borrowing totals, and title rankings using MySQL aggregation and window functions. Tabular reports can be exported as CSV. |
| 10 | Audit history | The system records important changes to loans and copy status, including the action, affected record, timestamp, and acting account. Administrators can inspect these records through the web interface. |

### Initial Circulation Rules

These are proposed project rules and can be revised during requirements review.

- A member may hold up to five active loans, with a standard loan period of 14 days.
- A member with overdue loans or a suspended account cannot borrow additional copies.
- An eligible loan may be renewed once for 14 days from its current due date, provided it is not overdue and no pending reservation exists for the title.
- Each copy may have at most one active loan. Concurrent checkout attempts must not issue the same copy twice.
- A member may have at most one pending reservation per title. A returned copy is offered to the earliest eligible reservation before general checkout.
- Overdue status is calculated from the due date and return state. Monetary fines are outside the initial release.

## Non-functional Requirements

| No. | Quality attribute | Planned requirement and verification |
| --- | --- | --- |
| 1 | Data integrity | Normalize the schema to at least Third Normal Form (3NF). Use primary keys, foreign keys, unique constraints, suitable data types, and validation constraints. Verify that invalid references, duplicate inventory codes, and inconsistent dates are rejected. |
| 2 | Transaction reliability | Checkout, return, and reservation fulfillment must commit or roll back together. Use InnoDB transactions and appropriate row locking; test rollback behavior and competing checkout requests. |
| 3 | Security and privacy | Hash login passwords using BCrypt, enforce authorization on the server, use parameterized queries, and keep credentials outside version control. Configure separate MySQL accounts and least-privilege grants for administration, application operations, and reporting. Demonstrate MySQL encryption functions on a selected sensitive contact field, with the key supplied outside the database scripts. |
| 4 | Performance | Target completion of common catalog searches and circulation requests within two seconds on the documented local test environment, using at least 10,000 copies and 50,000 historical loans. Record dataset size, test conditions, and timings; compare execution plans and timings before and after indexing selected queries. |
| 5 | Usability | Provide consistent navigation, clearly labeled forms, readable tables, pagination, and useful validation messages. Core workflows must be usable through the web interface without manual SQL execution. |
| 6 | Maintainability | Separate controllers, services, and data access code. Use consistent naming, version-controlled SQL scripts, documented business rules, and a clear division of responsibilities between Java and MySQL. |
| 7 | Reproducibility and recovery | Provide schema, database-object, and sample-data scripts, environment configuration guidance, and startup instructions. Verify a clean setup and a MySQL backup-and-restore procedure before final submission. |
| 8 | Testability | Validate normal operations, invalid input, role restrictions, referential integrity, transaction rollback, and reservation ordering. Include end-to-end checks from the web interface through MySQL and record the results. |

## Planned Core Entities

The following entities form the preliminary schema. Final attributes, keys, constraints, and indexes will be documented in the ERD and design submission.

| Entity | Purpose and representative attributes |
| --- | --- |
| `UserAccount` | Store member and staff identities: account ID, full name, email, password hash, role, account status, and membership date. |
| `Book` | Store bibliographic details for a title or edition: book ID, ISBN, title, publication year, category ID, and active status. |
| `BookCopy` | Track individual physical items: copy ID, book ID, unique inventory code, shelf location, and status. |
| `Author` | Store author identities: author ID and name. |
| `BookAuthor` | Resolve the many-to-many relationship between books and authors using book ID and author ID. |
| `Category` | Organize the catalog: category ID, unique name, and description. Each book has one primary category in the initial release. |
| `Loan` | Record borrowing transactions: loan ID, copy ID, member account ID, issuing staff ID, checkout date, due date, return date, and renewal count. |
| `Reservation` | Track title-level requests: reservation ID, book ID, member account ID, creation timestamp, status, and fulfillment timestamp. |
| `AuditLog` | Preserve database change history: audit ID, acting account ID, action, affected entity and record ID, change details, and timestamp. |

### Main Relationships

- A book has many physical copies and may have multiple authors through `BookAuthor`.
- A category contains many books.
- A member account has many loans and reservations; a staff account can issue many loans.
- A copy has many historical loans but at most one active loan.
- A book has many reservations, each associated with one member account.

### Planned MySQL Components

| Component | Planned use |
| --- | --- |
| Tables and constraints | Implement the normalized schema with InnoDB, referential integrity, and uniqueness rules. |
| Views | Provide reusable catalog-availability and overdue-loan queries. |
| Stored procedures | Implement at least `sp_checkout_book` and `sp_return_book` to centralize circulation checks and transactional updates. |
| Trigger | Record loan insertions or updates in `AuditLog`. Pass the authenticated application account into the audit context so actions remain attributable when database connections are pooled. |
| Reporting queries | Use `GROUP BY` for borrowing totals and window functions for title rankings. |
| Indexes and query analysis | Index justified search, join, and circulation fields. Use `EXPLAIN` and measured timings to document optimization decisions. |
| Database access controls | Supply account and privilege scripts with restricted operational and reporting access; keep schema administration separate. |

## Technology Stack

| Layer or purpose | Planned technology |
| --- | --- |
| Relational database | MySQL with InnoDB; all relational database operations run on MySQL. |
| Backend | Java and Spring Boot. |
| Web interface | Spring MVC, Thymeleaf, HTML, CSS, Bootstrap, and limited JavaScript for interface interactions. |
| Authentication and authorization | Spring Security with BCrypt password hashing and role-based access control. |
| Data access | Spring JDBC with parameterized queries and MySQL Connector/J, allowing SQL and stored procedures to remain explicit. |
| Build and dependencies | Maven. |
| Database development | MySQL Workbench or the MySQL command-line client. |
| Testing | JUnit and Spring Boot testing tools, plus integration tests against a dedicated MySQL test database. |
| Collaboration | Git and GitHub for source control, task tracking, and documentation. |

Exact runtime versions and setup commands will be recorded when the application is initialized and verified.

## Team Members and Roles

The following assignments are proposed primary responsibilities. All members will participate in requirements review, integration, testing, documentation, and the final presentation.

| Team member | Student ID | Email | Proposed role and responsibilities |
| --- | --- | --- | --- |
| Mai Dinh Vinh | V202502959 | 25vinh.md@vinuni.edu.vn | Database design and coordination: requirements, ERD, normalization, DDL, and milestone tracking. |
| Phan Minh Duc | V202502656 | 25duc.pm@vinuni.edu.vn | Backend and security: Spring Boot services, authentication, circulation workflows, stored-procedure integration, and database privileges. |
| Bui Duy Linh | V202502323 | 25linh.bd@vinuni.edu.vn | Web interface and reporting: catalog and staff pages, analytics, report exports, and end-to-end test coordination. |

Database procedures, triggers, query optimization, and final design decisions will be reviewed jointly so every member can explain the complete system.

## Project Timeline

All dates are in December 2026. Official course deadlines are identified in the milestone column; the remaining activities are the team's proposed working schedule.

| Date | Planned activities | Milestone or output |
| --- | --- | --- |
| December 13 | Confirm the topic, team, initial scope, and repository README. | Course deadline: team registration and topic selection. |
| December 14-17 | Refine requirements and business rules; draft the ERD, normalized schema, interface sketches, and task division. | Initial proposal and design draft ready for feedback. |
| December 18 | Evaluate other teams' proposals and record relevant feedback. | Course deadline: peer review. |
| December 19-22 | Revise the design; implement schema and seed scripts, authentication, catalog management, and core circulation procedures. | First integrated database and application workflows. |
| December 23-24 | Complete reservations, reports, audit logging, and role controls; run integration checks and query optimization experiments. | Feature-complete candidate and draft design documentation. |
| December 25 | Finalize the ERD, DDL, and documented task division. | Course deadline: design document submission. |
| December 26 | Resolve defects; verify clean installation, backup and restore, performance evidence, and end-to-end behavior; prepare the report and slides. | Release candidate and presentation rehearsal. |
| December 27 | Finalize the GitHub repository, project report, and presentation slides. | Course deadline: final submission and presentation slides. |
| December 28 | Deliver a 10-15 minute demonstration and answer questions. | Course deadline: final presentation. |

## Planned Deliverables

- A GitHub repository containing documented application code, SQL scripts, sample data, configuration guidance, and verified setup instructions.
- A design document covering requirements, ERD, normalization, tables, keys, indexes, and task division.
- A MySQL implementation with views, at least two stored procedures, an audit trigger, and database security configuration.
- A working website demonstrating entity management, circulation, authentication, analytics, and reporting.
- Test results and performance evidence, including selected query plans and before-and-after measurements.
- A final report and presentation slides in PDF format, supported by a reproducible live demonstration.
