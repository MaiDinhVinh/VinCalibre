/* Circulation page (staff). APIs: POST /api/loans/checkout, POST /api/loans/{id}/return, POST /api/loans/{id}/renew,
   GET /api/loans, GET /api/members, GET /api/copies, GET /api/books. The business rules (limit of 5 loans, overdue,
   suspended, reservation priority) are enforced by sp_checkout_book; the server message is shown as is. */
(async function () {
    'use strict';
    const me = await VCA.init(['LIBRARIAN', 'ADMIN']);
    if (!me) return;
    const { $, el, td, btn, badge } = VCA;
    const state = { page: 0, size: 12, status: 'ACTIVE' };

    /* ---------- pickers ---------- */
    const memberSearch = async (text) => (await VC.get('/api/members' + VC.query({ q: text, size: 8 }))).content;
    const memberRender = (m) => ({ title: m.fullName, sub: m.email + ' · #' + m.accountId + (m.accountStatus !== 'ACTIVE' ? ' · ' + VCA.label(m.accountStatus) : '') });
    const memberById = (id) => VC.get('/api/members/' + id);

    const copySearch = async (text) => {
        const [byCode, books] = await Promise.all([
            VC.get('/api/copies' + VC.query({ inventoryCode: text, availableOnly: true, size: 8 })),
            VC.get('/api/books' + VC.query({ q: text, size: 3 }))
        ]);
        const viaBooks = await Promise.all(books.content.map((b) => VC.get('/api/copies' + VC.query({ bookId: b.bookId, availableOnly: true, size: 4 }))));
        const seen = new Set(), out = [];
        [byCode, ...viaBooks].forEach((r) => r.content.forEach((c) => { if (!seen.has(c.copyId)) { seen.add(c.copyId); out.push(c); } }));
        return out;
    };
    const copyRender = (c) => ({ title: c.inventoryCode + ' — ' + c.bookTitle, sub: (c.shelfLocation || 'no shelf') + ' · ' + VCA.label(c.availabilityStatus) + ' · #' + c.copyId });
    const copyById = (id) => VC.get('/api/copies/' + id);

    const updateButton = () => { $('checkoutBtn').disabled = !(memberPicker.get() && copyPicker.get()); };
    const memberPicker = VCA.picker({ input: $('mSearch'), list: $('mList'), chosen: $('mChosen'), search: memberSearch, byId: memberById,
        render: memberRender, onPick: (m) => { showMemberWarnings(m); updateButton(); } });
    const copyPicker = VCA.picker({ input: $('cSearch'), list: $('cList'), chosen: $('cChosen'), search: copySearch, byId: copyById,
        render: copyRender, onPick: () => { updateButton(); }, emptyText: 'No available copy matches. Copies on loan are not listed.' });
    const filterMember = VCA.picker({ input: $('fMemberSearch'), list: $('fMemberList'), chosen: $('fMemberChosen'), search: memberSearch, byId: memberById,
        render: memberRender, onPick: () => { state.page = 0; loadLoans(); } });

    function showMemberWarnings(m) {
        const box = $('mWarn');
        box.replaceChildren();
        if (!m) return;
        const line = (text, kind) => box.appendChild(el('div', { className: 'mb-1' }, [badge(text, kind)]));
        line(m.activeLoansCount + ' / 5 active loans', m.activeLoansCount >= 5 ? 'red' : 'blue');
        if (m.overdueLoansCount > 0) line(m.overdueLoansCount + ' overdue — cannot borrow', 'red');
        if (m.accountStatus !== 'ACTIVE') line(VCA.label(m.accountStatus) + ' — cannot borrow', 'red');
    }

    /* ---------- checkout ---------- */
    $('checkoutForm').addEventListener('submit', async (e) => {
        e.preventDefault();
        const alertBox = $('checkoutAlert');
        alertBox.classList.add('d-none');
        const m = memberPicker.get(), c = copyPicker.get();
        if (!m || !c) return;
        try {
            const loan = await VCA.busy($('checkoutBtn'), VC.post('/api/loans/checkout', { copyId: c.copyId, memberId: m.accountId }));
            VCA.toast('Checked out “' + loan.bookTitle + '” to ' + loan.memberName + '. Due ' + VCA.fmtDate(loan.dueDate) + '.');
            memberPicker.clear(); copyPicker.clear(); endReservation();
            loadLoans();
        } catch (err) {
            if (err.status === 401) VCA.handle(err);
            else { alertBox.textContent = err.message; alertBox.classList.remove('d-none'); }
            updateButton();
        }
    });

    /* ---------- loans table ---------- */
    async function loadLoans() {
        const m = filterMember.get();
        const params = { status: state.status, memberId: m ? m.accountId : '', page: state.page, size: state.size };
        try { renderLoans(await VC.get('/api/loans' + VC.query(params))); }
        catch (e) { VCA.tableMessage($('loanBody'), 6, 'Could not load loans.'); VCA.handle(e); }
    }

    function loanStatus(l) {
        if (l.returnDate) return badge('Returned ' + VCA.fmtDate(l.returnDate), 'gray');
        if (l.overdue) return badge(l.daysOverdue + ' d overdue', 'red');
        return badge('Active', 'green');
    }

    function renderLoans(res) {
        const body = $('loanBody');
        if (!res.content.length) { VCA.tableMessage(body, 6, 'No loans found.'); VCA.pager($('loanPager'), null); return; }
        body.replaceChildren(...res.content.map((l) => {
            const actions = el('td', { className: 'vc-actions' });
            if (!l.returnDate) {
                actions.appendChild(btn('Return', 'btn-dark', () => doReturn(l), 'box-arrow-in-left'));
                const canRenew = !l.overdue && l.renewalCount < 1;
                const r = btn('Renew', 'btn-outline-dark', () => doRenew(l), 'arrow-repeat');
                if (!canRenew) { r.disabled = true; r.title = l.overdue ? 'Overdue loans cannot be renewed' : 'Already renewed once'; }
                actions.append(' ', r);
            }
            const bookCell = el('div', null, [el('div', { className: 'fw-semibold', text: l.bookTitle }), el('small', { className: 'text-secondary', text: l.inventoryCode })]);
            const memberCell = el('div', null, [el('div', { text: l.memberName }), el('small', { className: 'text-secondary', text: l.memberEmail })]);
            const due = el('span', { className: l.overdue ? 'late' : '', text: VCA.fmtDate(l.dueDate) + (l.renewalCount ? ' (renewed)' : '') });
            return el('tr', null, [td(bookCell), td(memberCell), td(VCA.fmtDate(l.checkoutDate), 'text-nowrap'), td(due, 'text-nowrap'), td(loanStatus(l)), actions]);
        }));
        VCA.pager($('loanPager'), res, (p) => { state.page = p; loadLoans(); });
    }

    async function doReturn(l) {
        const ok = await VCA.confirm({ title: 'Record return', message: 'Record the return of “' + l.bookTitle + '” (' + l.inventoryCode + ') from ' + l.memberName + '?', okLabel: 'Record return' });
        if (!ok) return;
        try {
            const r = await VC.post('/api/loans/' + l.loanId + '/return');
            let msg = 'Return recorded for ' + l.inventoryCode + '.';
            if (r.hasPendingReservation) {
                let who = 'member #' + r.nextReservedMemberId;
                try { who = (await VC.get('/api/members/' + r.nextReservedMemberId)).fullName; } catch (e) { /* keep the ID */ }
                msg += ' Hold this copy: reserved by ' + who + '.';
            }
            VCA.toast(msg);
            loadLoans();
            if (reservedBookId && !copyPicker.get()) prefillReservedCopy();
        } catch (e) { VCA.handle(e); }
    }

    async function doRenew(l) {
        try { const r = await VC.post('/api/loans/' + l.loanId + '/renew'); VCA.toast('Renewed. New due date ' + VCA.fmtDate(r.dueDate) + '.'); loadLoans(); }
        catch (e) { VCA.handle(e); }
    }

    document.querySelectorAll('#statusGroup [data-status]').forEach((b) => b.addEventListener('click', () => {
        state.status = b.dataset.status; state.page = 0;
        document.querySelectorAll('#statusGroup .btn').forEach((x) => x.classList.toggle('active', x === b));
        loadLoans();
    }));
    $('filterForm').addEventListener('submit', (e) => e.preventDefault());

    /* ---------- fulfilling a reservation: opened from the Reservations page with ?memberId=&bookId= ---------- */
    let reservedBookId = null;
    function endReservation() { reservedBookId = null; $('reservationInfo').classList.add('d-none'); }

    /* Selects a copy of the reserved book, or explains why there is none to hand over yet. */
    async function prefillReservedCopy() {
        const [book, copies] = await Promise.all([VC.get('/api/books/' + reservedBookId), VC.get('/api/books/' + reservedBookId + '/copies')]);
        const free = copies.find((c) => c.availabilityStatus === 'AVAILABLE');
        const info = $('reservationInfo');
        if (free) {
            copyPicker.set(free);
            info.textContent = 'Reservation for “' + book.title + '”: copy ' + free.inventoryCode + ' is selected. Click Check out to finish.';
        } else {
            const onLoan = await Promise.all(copies.filter((c) => c.onLoan).map(async (c) => {
                const loan = (await VC.get('/api/loans' + VC.query({ status: 'ACTIVE', copyId: c.copyId, size: 1 }))).content[0];
                return c.inventoryCode + (loan ? ' (' + loan.memberName + ')' : '');
            }));
            info.textContent = 'Reservation for “' + book.title + '”: no copy is available yet, so it cannot be checked out. '
                + (onLoan.length ? 'On loan: ' + onLoan.join(', ') + '. Record a return below and the copy will be selected here.' : 'It has no copies in service.');
        }
        info.className = 'alert ' + (free ? 'alert-info' : 'alert-warning');
    }

    /* ---------- start (a member can be preselected with ?memberId=) ---------- */
    const preset = VCA.params().get('memberId');
    const presetBook = VCA.params().get('bookId');
    if (preset && /^\d+$/.test(preset)) { try { memberPicker.set(await memberById(Number(preset))); } catch (e) { /* ignore */ } }
    if (presetBook && /^\d+$/.test(presetBook)) {
        reservedBookId = Number(presetBook);
        try { await prefillReservedCopy(); } catch (e) { endReservation(); VCA.handle(e); }
    }
    loadLoans();
})();
