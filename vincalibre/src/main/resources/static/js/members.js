/* Members page (staff). APIs: GET/POST /api/members, PUT /api/members/{id}, PATCH /api/members/{id}/status,
   GET /api/members/{id}/loans. Historical loans stay visible whatever the membership status. */
(async function () {
    'use strict';
    const me = await VCA.init(['LIBRARIAN', 'ADMIN']);
    if (!me) return;
    const { $, el, td, btn, badge } = VCA;
    const state = { page: 0, size: 12 };
    let editing = null, statusTarget = null, statusNew = null;
    const hist = { member: null, page: 0 };

    async function load() {
        const params = { q: $('fQ').value.trim(), status: $('fStatus').value, page: state.page, size: state.size };
        try { render(await VC.get('/api/members' + VC.query(params))); }
        catch (e) { VCA.tableMessage($('memberBody'), 6, 'Could not load members.'); VCA.handle(e); }
    }

    function statusMenu(m) {
        const wrap = el('div', { className: 'btn-group' });
        const toggle = el('button', { className: 'btn btn-outline-dark dropdown-toggle', text: 'Status', attrs: { type: 'button', 'data-bs-toggle': 'dropdown', 'aria-expanded': 'false' } });
        const menu = el('ul', { className: 'dropdown-menu dropdown-menu-end' });
        [['ACTIVE', 'Activate'], ['SUSPENDED', 'Suspend borrowing'], ['INACTIVE', 'Deactivate']].forEach(([code, label]) => {
            const b = el('button', { className: 'dropdown-item', text: label, attrs: { type: 'button' } });
            if (m.accountStatus === code) b.classList.add('disabled');
            b.addEventListener('click', () => openStatus(m, code, label));
            menu.appendChild(el('li', null, [b]));
        });
        wrap.append(toggle, menu);
        return wrap;
    }

    function render(res) {
        const body = $('memberBody');
        if (!res.content.length) { VCA.tableMessage(body, 6, 'No members match your search.'); VCA.pager($('memberPager'), null); return; }
        body.replaceChildren(...res.content.map((m) => {
            const who = el('div', null, [el('div', { className: 'fw-semibold', text: m.fullName }), el('small', { className: 'text-secondary', text: m.email + (m.phone ? ' · ' + m.phone : '') + ' · #' + m.accountId })]);
            return el('tr', null, [
                td(who), td(VCA.fmtDate(m.membershipDate), 'text-nowrap'),
                td(badge(m.accountStatus, VCA.statusKind(m.accountStatus))),
                td(m.activeLoansCount + ' / 5', 'text-center'),
                td(m.overdueLoansCount ? el('span', { className: 'late', text: m.overdueLoansCount }) : '0', 'text-center'),
                el('td', { className: 'vc-actions' }, [btn('Loans', 'btn-outline-dark', () => openHistory(m), 'clock-history'), document.createTextNode(' '),
                    btn('Edit', 'btn-outline-dark', () => openForm(m), 'pencil'), document.createTextNode(' '), statusMenu(m)])
            ]);
        }));
        VCA.pager($('memberPager'), res, (p) => { state.page = p; load(); });
    }

    /* ---------- register / edit ---------- */
    function openForm(m) {
        editing = m || null;
        const f = $('memberForm');
        VCA.clearErrors(f); f.reset();
        $('memberModalTitle').textContent = m ? 'Edit member' : 'Register member';
        $('passwordField').classList.toggle('d-none', !!m);
        if (m) { $('mName').value = m.fullName; $('mEmail').value = m.email; $('mPhone').value = m.phone || ''; }
        VCA.modal('memberModal').show();
    }
    $('memberForm').addEventListener('submit', async (e) => {
        e.preventDefault();
        const f = $('memberForm');
        VCA.clearErrors(f);
        const base = { fullName: $('mName').value.trim(), email: $('mEmail').value.trim() };
        const phone = $('mPhone').value.trim();
        // Send the phone only when it changed, so a number we could not decrypt is never wiped by accident.
        if (phone !== ((editing && editing.phone) || '')) base.phone = phone;
        try {
            if (editing) await VCA.busy($('memberSave'), VC.put('/api/members/' + editing.accountId, base));
            else await VCA.busy($('memberSave'), VC.post('/api/members', Object.assign(base, { password: $('mPassword').value })));
            VCA.modal('memberModal').hide();
            VCA.toast(editing ? 'Member updated.' : 'Member registered.');
            load();
        } catch (err) { if (err.status === 401) VCA.handle(err); else VCA.showErrors(f, err); }
    });

    /* ---------- status ---------- */
    function openStatus(m, code, label) {
        statusTarget = m; statusNew = code;
        VCA.clearErrors($('statusForm')); $('sReason').value = '';
        $('statusModalTitle').textContent = label;
        const effect = { ACTIVE: 'The member will be able to borrow again.', SUSPENDED: 'The member will not be able to borrow until reactivated. Existing loans stay on record.', INACTIVE: 'The membership is closed. Borrowing history is kept.' }[code];
        $('statusText').textContent = m.fullName + ' (' + m.email + '). ' + effect;
        $('statusSave').className = 'btn ' + (code === 'ACTIVE' ? 'btn-dark' : 'btn-danger');
        VCA.modal('statusModal').show();
    }
    $('statusForm').addEventListener('submit', async (e) => {
        e.preventDefault();
        const f = $('statusForm');
        VCA.clearErrors(f);
        try {
            await VCA.busy($('statusSave'), VC.patch('/api/members/' + statusTarget.accountId + '/status', { accountStatus: statusNew, reason: $('sReason').value.trim() || null }));
            VCA.modal('statusModal').hide();
            VCA.toast(statusTarget.fullName + ' is now ' + VCA.label(statusNew).toLowerCase() + '.');
            load();
        } catch (err) { if (err.status === 401) VCA.handle(err); else VCA.showErrors(f, err); }
    });

    /* ---------- borrowing history ---------- */
    function openHistory(m) {
        hist.member = m; hist.page = 0; $('hActive').checked = false;
        $('historyTitle').textContent = 'Borrowing history — ' + m.fullName;
        VCA.modal('historyModal').show();
        loadHistory();
    }
    async function loadHistory() {
        const body = $('historyBody');
        try {
            const res = await VC.get('/api/members/' + hist.member.accountId + '/loans' + VC.query({ activeOnly: $('hActive').checked ? true : '', page: hist.page, size: 8 }));
            if (!res.content.length) { VCA.tableMessage(body, 5, 'No loans.'); VCA.pager($('historyPager'), null); return; }
            body.replaceChildren(...res.content.map((l) => {
                const st = l.returnDate ? badge('Returned', 'gray') : (l.overdue ? badge(l.daysOverdue + ' d overdue', 'red') : badge('Active', 'green'));
                return el('tr', null, [td(el('div', null, [el('div', { className: 'fw-semibold', text: l.bookTitle }), el('small', { className: 'text-secondary', text: l.inventoryCode })])),
                    td(VCA.fmtDate(l.checkoutDate), 'text-nowrap'), td(VCA.fmtDate(l.dueDate), 'text-nowrap'), td(VCA.fmtDate(l.returnDate), 'text-nowrap'), td(st)]);
            }));
            VCA.pager($('historyPager'), res, (p) => { hist.page = p; loadHistory(); });
        } catch (e) { VCA.handle(e); }
    }
    $('hActive').addEventListener('change', () => { hist.page = 0; loadHistory(); });

    $('btnNew').addEventListener('click', () => openForm(null));
    const reload = () => { state.page = 0; load(); };
    $('filterForm').addEventListener('submit', (e) => { e.preventDefault(); reload(); });
    $('fQ').addEventListener('input', VCA.debounce(reload, 300));
    $('fStatus').addEventListener('change', reload);
    load();
})();
