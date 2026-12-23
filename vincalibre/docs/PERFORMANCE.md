# Performance tuning: before and after

**Test setup.** MySQL 8.4 in Docker with default settings, run on December 23, 2026. Separate database
`vincalibre_perf` with 5,000 books, 10,000 copies, 2,000 members and 51,500 loans (1,500 open, 300 overdue).
Times come from `EXPLAIN ANALYZE`, median of 3 runs, data already in memory. They measure the SQL only, not the
web page, and will differ on your computer.

| Query (where the app uses it) | Change | Before | After | Faster |
|---|---|---|---|---|
| Catalog page, first 12 books | View `v_catalog_availability` joins on the unique column `open_copy_id` | 82 ms | 41 ms | 2x |
| Overdue report, first 20 rows | Index `idx_loan_open_due (return_date, due_date)` | 4.7 ms | 0.16 ms | about 29x |
| Open loans of one member (every checkout) | Index `idx_loan_member_open (member_id, return_date)` | 7.4 ms | 0.007 ms | about 1,000x |
| Daily borrowing totals, last 30 days | Index `idx_loan_checkout_date (checkout_date)` | 7.8 ms | 0.6 ms | about 13x |

## What changed in the plans

1. **Catalog page.** The old view looked up every copy's whole loan history through `idx_loan_copy` (about 5 rows for
   each of 10,000 copies), then threw away the returned ones. `open_copy_id` equals `copy_id` only while a loan is
   open and is unique, so the new plan does a *single-row covering index lookup*. The script checks that the old and
   new views return identical rows (0 differences).
2. **Overdue report.** Before: read all 2,001 accounts, look up each one's open loans, then sort. After: an *index
   range scan* that starts at the oldest due date and stops after 20 rows, with no sort.
3. **Open loans of one member.** Before: *table scan* of 51,500 loans. After: *covering index lookup* of 1 row. For
   the "before" run `idx_loan_open_due` is hidden too, because MySQL would otherwise fall back to it.
4. **Daily totals.** Before: *table scan* of 51,500 loans. After: *covering index range scan* of the 1,527 loans in
   the period.

## Known limits

- The catalog still computes availability for all books before it takes the first 12. At 5,000 books that is 41 ms,
  well inside the 2-second target in the project README.
- Title search uses `LIKE '%text%'`, so it finds text inside words but cannot use an index. The full-text index
  `ftx_book_title` can avoid the scan but only matches whole words or word beginnings, so the app keeps `LIKE`.
- Partitioning is not used: MySQL does not allow it on InnoDB tables with foreign keys, and `loan` needs its foreign keys.

## Run it yourself

From the `vincalibre` folder, after loading `schema.sql`:

```
mysql -u root -p < src/main/resources/db/perf/perf_setup.sql
mysql -u root -p vincalibre_perf < src/main/resources/db/objects.sql
mysql -u root -p -t vincalibre_perf < src/main/resources/db/perf/perf_compare.sql
```

Remove the test database afterwards with `DROP DATABASE vincalibre_perf;`.
