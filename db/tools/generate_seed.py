"""Generate db/seed.sql (demo data) for VinCalibre.

Usage:  pip install bcrypt && python3 db/tools/generate_seed.py > db/seed.sql
Output is deterministic for a given RANDOM_SEED (bcrypt salts excepted, unless
CACHE is reused). The simulation walks day by day so every generated row obeys
the circulation rules in the README and ERD note.
"""
import datetime as dt
import json
import random
import sys
import unicodedata
from pathlib import Path

import bcrypt

sys.path.insert(0, str(Path(__file__).resolve().parent))
from catalog_data import BOOKS, CATEGORIES, FAMILY, GIVEN, MIDDLE  # noqa: E402

RANDOM_SEED = 3030
DEMO_PASSWORD = "VinCalibre@2026"
TODAY = dt.date(2026, 12, 21)          # "now" for the demo data set
SIM_START = dt.date(2025, 9, 1)        # first day of circulation history
LOAN_DAYS, MAX_OPEN_LOANS = 14, 5
N_LIBRARIANS, N_MEMBERS = 4, 90

rnd = random.Random(RANDOM_SEED)


def q(v):
    if v is None:
        return "NULL"
    if isinstance(v, bool):
        return "TRUE" if v else "FALSE"
    if isinstance(v, (int, float)):
        return str(v)
    if isinstance(v, dt.datetime):
        return f"'{v:%Y-%m-%d %H:%M:%S}'"
    if isinstance(v, dt.date):
        return f"'{v:%Y-%m-%d}'"
    return "'" + str(v).replace("\\", "\\\\").replace("'", "''") + "'"


def insert(table, cols, rows, chunk=100):
    out = []
    for i in range(0, len(rows), chunk):
        vals = ",\n".join("(" + ", ".join(q(v) for v in r) + ")" for r in rows[i:i + chunk])
        out.append(f"INSERT INTO {table} ({', '.join(cols)}) VALUES\n{vals};")
    return "\n".join(out)


def ascii_slug(s):
    s = s.replace("Đ", "D").replace("đ", "d")
    return "".join(c for c in unicodedata.normalize("NFKD", s) if c.isascii()).lower()


def isbn13(n):
    core = f"978604{n:06d}"                       # 978-604 = Vietnam group; numbers are fictional
    s = sum(int(d) * (1 if i % 2 == 0 else 3) for i, d in enumerate(core))
    d = str((10 - s % 10) % 10)
    return f"{core[:3]}-{core[3:6]}-{core[6:9]}-{core[9:12]}-{d}"


def at(day, h0=8, h1=19):
    return dt.datetime.combine(day, dt.time(rnd.randint(h0, h1 - 1), rnd.randint(0, 59), rnd.randint(0, 59)))


# ---------------------------------------------------------------- categories, authors, books
cat_id = {name: i + 1 for i, (name, _) in enumerate(CATEGORIES)}
author_id, book_rows, book_author_rows = {}, [], []
for b_id, (title, authors, year, cat) in enumerate(BOOKS, start=1):
    isbn = None if year is None or rnd.random() < 0.04 else isbn13(rnd.randint(0, 999999))
    active = rnd.random() > 0.04
    book_rows.append((b_id, isbn, title, year, cat_id[cat], active))
    for a in authors:
        author_id.setdefault(a, len(author_id) + 1)
        book_author_rows.append((b_id, author_id[a]))
# ensure ISBNs unique
seen = set()
for i, r in enumerate(book_rows):
    if r[1] is not None:
        while r[1] in seen:
            r = (r[0], isbn13(rnd.randint(0, 999999))) + r[2:]
        seen.add(r[1]); book_rows[i] = r

# ---------------------------------------------------------------- copies
SHELF_PREFIX = {c: f"{chr(65 + i)}" for i, c in enumerate(cat_id)}
copy_rows, copies_of = [], {}
for b_id, (title, _, _, cat) in enumerate(BOOKS, start=1):
    popular = cat in ("Computer Science", "Databases", "Vietnamese Literature", "Literature")
    n = rnd.choice([2, 3, 3, 4, 5]) if popular else rnd.choice([1, 2, 2, 3])
    for k in range(1, n + 1):
        c_id = len(copy_rows) + 1
        code = f"VC-{b_id:04d}-{k:02d}"
        shelf = f"{SHELF_PREFIX[cat]}{rnd.randint(1, 6)}-{rnd.randint(1, 8):02d}"
        copy_rows.append([c_id, b_id, code, shelf, "IN_SERVICE"])
        copies_of.setdefault(b_id, []).append(c_id)
inactive_books = {r[0] for r in book_rows if not r[5]}
for c in copy_rows:                               # inactive titles: copies withdrawn
    if c[1] in inactive_books:
        c[4] = "WITHDRAWN"

# ---------------------------------------------------------------- users
hash_cache = {}
def pw_hash():
    return bcrypt.hashpw(DEMO_PASSWORD.encode(), bcrypt.gensalt(rounds=10)).decode()

users, used_emails = [], set()
def add_user(name, role, status, joined, email=None):
    if email is None:
        parts = ascii_slug(name).split()
        base = f"{parts[-1]}.{''.join(p[0] for p in parts[:-1])}"
        email, n = f"{base}@student.vincalibre.test", 1
        while email in used_emails:
            n += 1; email = f"{base}{n}@student.vincalibre.test"
    used_emails.add(email)
    users.append([len(users) + 1, name, email, pw_hash(), role, status, joined])
    return len(users)

def rand_name():
    return f"{rnd.choice(FAMILY)} {rnd.choice(MIDDLE)} {rnd.choice(GIVEN)}"

admin_id = add_user("Quản Trị Viên", "ADMIN", "ACTIVE", dt.date(2025, 8, 1), "admin@vincalibre.test")
librarians = [add_user(rand_name(), "LIBRARIAN", "ACTIVE", dt.date(2025, 8, 15),
                       f"librarian{i}@vincalibre.test") for i in range(1, N_LIBRARIANS + 1)]
users[librarians[-1] - 1][5] = "INACTIVE"         # a former staff member (still referenced by loans)
active_librarians = librarians[:-1]
add_user("Demo Member", "MEMBER", "ACTIVE", dt.date(2025, 9, 1), "member@vincalibre.test")
for _ in range(N_MEMBERS - 1):
    joined = SIM_START + dt.timedelta(days=int(rnd.triangular(0, (TODAY - SIM_START).days - 20, 0)))
    add_user(rand_name(), "MEMBER", "ACTIVE", joined)
members = [u for u in users if u[4] == "MEMBER"]
for u in rnd.sample(members[1:], 6):
    u[5] = "INACTIVE"
inactive_members = {u[0] for u in members if u[5] == "INACTIVE"}
INACTIVE_CUTOFF = dt.date(2026, 6, 1)             # inactive members stop borrowing before this

# ---------------------------------------------------------------- circulation simulation
HOT = {"Computer Science": 3.0, "Databases": 3.0, "Vietnamese Literature": 2.0, "Literature": 1.5, "Mathematics": 1.5}
book_weight = {b: rnd.paretovariate(1.5) * HOT.get(BOOKS[b - 1][3], 1.0) for b in copies_of}
last_return = {}                                  # copy -> datetime of its latest return
loans, audit = [], []
open_by_copy, open_by_member = {}, {}             # copy -> loan idx ; member -> set(loan idx)
pending = {}                                      # (book, member) -> reservation idx
reservations = []
lost_copies = set()
member_activity = {u[0]: rnd.uniform(0.3, 2.0) for u in members}

def log(actor, action, entity, rec, details, when):
    audit.append([len(audit) + 1, actor, action, entity, rec, json.dumps(details, ensure_ascii=False), when])

day = SIM_START
while day < TODAY:
    # 1) returns due today
    for idx in [i for i in list(open_by_copy.values()) if loans[i]["plan_return"] == day]:
        L = loans[idx]
        L["return_date"] = max(at(day), L["checkout_date"] + dt.timedelta(hours=1))
        last_return[L["copy_id"]] = L["return_date"]
        del open_by_copy[L["copy_id"]]; open_by_member[L["member_id"]].discard(idx)
        staff = rnd.choice(active_librarians)
        log(staff, "RETURN", "loan", idx + 1, {"copy_id": L["copy_id"], "late": L["return_date"].date() > L["due_date"]}, L["return_date"])
    # 2) renewals: open, not overdue, no pending reservation for the title
    for idx in list(open_by_copy.values()):
        L = loans[idx]
        if L["want_renew"] and L["renewal_count"] == 0 and day == L["due_date"] - dt.timedelta(days=2):
            if not any(k[0] == L["book_id"] for k in pending):
                L["renewal_count"] = 1; L["due_date"] += dt.timedelta(days=LOAN_DAYS)
                log(L["member_id"], "RENEW", "loan", idx + 1, {"new_due_date": str(L["due_date"])}, at(day))
            else:
                L["plan_return"] = min(L["plan_return"], L["due_date"])
    # 3) occasional lost copy (only copies not on loan)
    if rnd.random() < 0.02:
        cands = [c for c in copy_rows if c[4] == "IN_SERVICE" and c[0] not in open_by_copy]
        c = rnd.choice(cands); c[4] = "LOST" if rnd.random() < 0.7 else "WITHDRAWN"; lost_copies.add(c[0])
        log(rnd.choice(active_librarians), "STATUS_CHANGE", "book_copy", c[0], {"from": "IN_SERVICE", "to": c[4]}, at(day))
    # 4) checkouts
    weekday_factor = 0.4 if day.weekday() == 6 else 1.0
    term = 0.35 if (day.month in (7, 8) or (day.month == 1 and day.day > 20)) else 1.0
    n_checkouts = int(rnd.gauss(5.0, 1.5) * weekday_factor * term)
    eligible = [u for u in members if u[6] <= day
                and not (u[0] in inactive_members and day >= INACTIVE_CUTOFF - dt.timedelta(days=45))
                and len(open_by_member.get(u[0], ())) < MAX_OPEN_LOANS
                and not any(loans[i]["due_date"] < day for i in open_by_member.get(u[0], ()))]
    for _ in range(max(0, n_checkouts)):
        if not eligible:
            break
        m = rnd.choices(eligible, weights=[member_activity[u[0]] for u in eligible])[0][0]
        if len(open_by_member.get(m, ())) >= MAX_OPEN_LOANS:
            continue
        b = rnd.choices(list(book_weight), weights=list(book_weight.values()))[0]
        if b in inactive_books:
            continue
        free = [c for c in copies_of[b] if c not in open_by_copy and copy_rows[c - 1][4] == "IN_SERVICE"]
        queue = sorted((reservations[i]["created_at"], k) for k, i in pending.items() if k[0] == b)
        if not free:
            # all copies busy: maybe place a reservation
            if (b, m) not in pending and rnd.random() < 0.5 and any(c not in lost_copies for c in copies_of[b]):
                pending[(b, m)] = len(reservations)
                reservations.append({"book_id": b, "member_id": m, "created_at": at(day), "status": "PENDING", "fulfilled_at": None})
                log(m, "RESERVE", "reservation", len(reservations), {"book_id": b}, reservations[-1]["created_at"])
            continue
        res_idx = None
        if queue:                                 # earliest pending reservation gets the copy
            m = queue[0][1][1]
            if len(open_by_member.get(m, ())) >= MAX_OPEN_LOANS or any(loans[i]["due_date"] < day for i in open_by_member.get(m, ())):
                continue
            res_idx = pending.pop((b, m))
        if (b, m) in pending:
            res_idx = pending.pop((b, m))
        c = rnd.choice(free)
        co = at(day)
        if res_idx is not None and co <= reservations[res_idx]["created_at"]:
            co = reservations[res_idx]["created_at"] + dt.timedelta(minutes=rnd.randint(5, 120))
        if c in last_return and co <= last_return[c]:   # copy came back earlier today
            co = last_return[c] + dt.timedelta(minutes=rnd.randint(10, 90))
        due = co.date() + dt.timedelta(days=LOAN_DAYS)
        want_renew = rnd.random() < 0.22
        late = rnd.random() < (0.35 if day > TODAY - dt.timedelta(days=40) else 0.10)
        if m in inactive_members:
            want_renew, late = False, False
        horizon = due + (dt.timedelta(days=LOAN_DAYS) if want_renew else dt.timedelta(0))
        plan = co.date() + dt.timedelta(days=max(2, int(rnd.triangular(2, (horizon - co.date()).days, (horizon - co.date()).days - 2))))
        if late:
            plan = horizon + dt.timedelta(days=rnd.randint(1, 25))
        idx = len(loans)
        loans.append({"copy_id": c, "book_id": b, "member_id": m, "issued_by": rnd.choice(active_librarians if day > dt.date(2026, 3, 1) else librarians),
                      "checkout_date": co, "due_date": due, "return_date": None, "renewal_count": 0,
                      "plan_return": plan, "want_renew": want_renew})
        open_by_copy[c] = idx; open_by_member.setdefault(m, set()).add(idx)
        log(loans[idx]["issued_by"], "CHECKOUT", "loan", idx + 1, {"copy_id": c, "member_id": m, "due_date": str(due)}, co)
        if res_idx is not None:
            R = reservations[res_idx]; R["status"] = "FULFILLED"; R["fulfilled_at"] = co
            log(loans[idx]["issued_by"], "FULFILL", "reservation", res_idx + 1, {"loan_id": idx + 1}, co)
    # 5) some pending reservations get cancelled
    for k, i in list(pending.items()):
        if rnd.random() < 0.01:
            reservations[i]["status"] = "CANCELLED"; del pending[k]
            log(k[1], "CANCEL", "reservation", i + 1, {"book_id": k[0]}, at(day))
    day += dt.timedelta(days=1)

# a few suspended members: those with the most overdue open loans, plus one clean case
overdue_members = sorted({loans[i]["member_id"] for i in open_by_copy.values() if loans[i]["due_date"] < TODAY})
for m in overdue_members[:4]:
    users[m - 1][5] = "SUSPENDED"
    log(admin_id, "SUSPEND", "user_account", m, {"reason": "overdue loans"}, at(TODAY - dt.timedelta(days=1)))

# ---------------------------------------------------------------- emit SQL
audit.sort(key=lambda a: a[6])
for i, a in enumerate(audit, start=1):
    a[0] = i

out = []
w = out.append
w(f"""-- =============================================================================
-- VinCalibre - demo data. Load right after schema.sql:
--     mysql -u root -p vincalibre < db/seed.sql
-- Re-runnable: empties every table first, then inserts with explicit ids.
-- Generated by db/tools/generate_seed.py (RANDOM_SEED={RANDOM_SEED}); edit that, not this file.
--
-- Demo sign-in (every account uses the same password):
--     password : {DEMO_PASSWORD}      (BCrypt, cost 10, one salt per user)
--     admin    : admin@vincalibre.test
--     librarian: librarian1@vincalibre.test .. librarian{N_LIBRARIANS - 1}@vincalibre.test
--                (librarian{N_LIBRARIANS}@ is INACTIVE)
--     member   : member@vincalibre.test   (plus {N_MEMBERS - 1} generated members @student.vincalibre.test)
--
-- Data is anchored at {TODAY} ("today"): loans run from {SIM_START} to then.
-- Titles and authors are real; ISBNs, people and emails are fictional.
-- =============================================================================
USE vincalibre;
SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;
TRUNCATE TABLE audit_log;
TRUNCATE TABLE reservation;
TRUNCATE TABLE loan;
TRUNCATE TABLE book_copy;
TRUNCATE TABLE book_author;
TRUNCATE TABLE book;
TRUNCATE TABLE author;
TRUNCATE TABLE category;
TRUNCATE TABLE user_account;
SET FOREIGN_KEY_CHECKS = 1;

START TRANSACTION;
""")
w("-- user_account: %d rows" % len(users))
w(insert("user_account", ["account_id", "full_name", "email", "password_hash", "role", "account_status", "membership_date"], users))
w("\n-- category: %d rows" % len(CATEGORIES))
w(insert("category", ["category_id", "name", "description"], [(i + 1, n, d) for i, (n, d) in enumerate(CATEGORIES)]))
w("\n-- author: %d rows" % len(author_id))
w(insert("author", ["author_id", "author_name"], [(i, n) for n, i in author_id.items()]))
w("\n-- book: %d rows" % len(book_rows))
w(insert("book", ["book_id", "isbn", "title", "publication_year", "category_id", "is_active"], book_rows))
w("\n-- book_author: %d rows" % len(book_author_rows))
w(insert("book_author", ["book_id", "author_id"], book_author_rows))
w("\n-- book_copy: %d rows" % len(copy_rows))
w(insert("book_copy", ["copy_id", "book_id", "inventory_code", "shelf_location", "copy_status"], copy_rows))
loan_rows = [(i + 1, L["copy_id"], L["member_id"], L["issued_by"], L["checkout_date"], L["due_date"], L["return_date"], L["renewal_count"]) for i, L in enumerate(loans)]
n_open = sum(1 for L in loans if L["return_date"] is None)
w(f"\n-- loan: {len(loans)} rows ({n_open} open, of which {sum(1 for L in loans if L['return_date'] is None and L['due_date'] < TODAY)} overdue on {TODAY})")
w(insert("loan", ["loan_id", "copy_id", "member_id", "issued_by", "checkout_date", "due_date", "return_date", "renewal_count"], loan_rows))
res_rows = [(i + 1, R["book_id"], R["member_id"], R["created_at"], R["status"], R["fulfilled_at"]) for i, R in enumerate(reservations)]
w("\n-- reservation: %d rows" % len(res_rows))
w(insert("reservation", ["reservation_id", "book_id", "member_id", "created_at", "status", "fulfilled_at"], res_rows))
w("\n-- audit_log: %d rows" % len(audit))
w(insert("audit_log", ["audit_id", "actor_id", "action", "entity_name", "record_id", "change_details", "created_at"], audit))
w("\nCOMMIT;")
total = len(users) + len(CATEGORIES) + len(author_id) + len(book_rows) + len(book_author_rows) + len(copy_rows) + len(loans) + len(reservations) + len(audit)
w(f"-- total rows: {total}")
print("\n".join(out))
