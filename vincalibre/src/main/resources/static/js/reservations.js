/* Reservations page. Member: GET /api/reservations/my. Staff: GET /api/reservations (filters bookId, memberId, status)
   and POST /api/reservations with a memberId. Both: POST /api/reservations/{id}/cancel (pending only). */
(async function () {
    'use strict';
    const me = await VCA.init();
    if (!me) return;
    const { $, el, td, btn, badge } = VCA;
    const staff = VCA.isStaff();
    const state = { page: 0, size: 15, status: 'PENDING' };
    const cols = staff ? 6 : 5;

    const bookSearch = (t) => VC.get('/api/books' + VC.query({ q: t, size: 8 })).then((r) => r.content);
    const bookRender = (b) => ({ title: b.title, sub: (b.isbn || 'no ISBN') + ' · #' + b.bookId + ' · ' + b.availableCopies + ' available' });
    const bookById = (id) => VC.get('/api/books/' + id);
    const memberSearch = (t) => VC.get('/api/members' + VC.query({ q: t, size: 8 })).then((r) => r.content);
    const memberRender = (m) => ({ title: m.fullName, sub: m.email + ' · #' + m.accountId });
    const memberById = (id) => VC.get('/api/members/' + id);

    let fBook = null, fMember = null, nMember = null, nBook = null;
    if (staff) {
        const reload = () => { state.page = 0; load(); };
        fBook = VCA.picker({ input: $('fBookSearch'), list: $('fBookList'), chosen: $('fBookChosen'), search: bookSearch, byId: bookById, render: bookRender, onPick: reload });
        fMember = VCA.picker({ input: $('fMemberSearch'), list: $('fMemberList'), chosen: $('fMemberChosen'), search: memberSearch, byId: memberById, render: memberRender, onPick: reload });
        const ready = () => { $('newSave').disabled = !(nMember.get() && nBook.get()); };
        nMember = VCA.picker({ input: $('nMemberSearch'), list: $('nMemberList'), chosen: $('nMemberChosen'), search: memberSearch, byId: memberById, render: memberRender, onPick: ready });
        nBook = VCA.picker({ input: $('nBookSearch'), list: $('nBookList'), chosen: $('nBookChosen'), search: bookSearch, byId: bookById, render: bookRender, onPick: ready });
    }

    async function load() {
        try {
            let res;
            if (staff) {
                res = await VC.get('/api/reservations' + VC.query({ status: state.status, bookId: fBook.get() ? fBook.get().bookId : '',
                    memberId: fMember.get() ? fMember.get().accountId : '', page: state.page, size: state.size }));
            } else {
                res = await VC.get('/api/reservations/my' + VC.query({ status: state.status, page: state.page, size: state.size }));
            }
            render(res);
        } catch (e) { VCA.tableMessage($('resBody'), cols, 'Could not load reservations.'); VCA.handle(e); }
    }

    function render(res) {
        const body = $('resBody');
        if (!res.content.length) { VCA.tableMessage(body, cols, state.status === 'PENDING' ? 'No pending reservations.' : 'No reservations found.'); VCA.pager($('resPager'), null); return; }
        body.replaceChildren(...res.content.map((r) => {
            const pos = r.status === 'PENDING' && r.queuePosition ? '#' + r.queuePosition : '—';
            const actions = el('td', { className: 'vc-actions' });
            if (r.status === 'PENDING') {
                if (staff) actions.append(el('a', { className: 'btn btn-dark', attrs: { href: '/circulation?memberId=' + r.memberId + '&bookId=' + r.bookId } }, [el('i', { className: 'bi bi-box-arrow-right' }), document.createTextNode(' Check out')]), ' ');
                actions.appendChild(btn('Cancel', 'btn-outline-danger', () => cancel(r), 'x-circle'));
            }
            const cells = [td(pos, 'text-center fw-semibold'), td(r.bookTitle, 'fw-semibold')];
            if (staff) cells.push(td(el('div', null, [el('div', { text: r.memberName }), el('small', { className: 'text-secondary', text: r.memberEmail })])));
            cells.push(td(VCA.fmtDateTime(r.createdAt), 'text-nowrap'),
                td(el('span', null, [badge(r.status, VCA.statusKind(r.status))]).firstChild),
                actions);
            return el('tr', null, cells);
        }));
        VCA.pager($('resPager'), res, (p) => { state.page = p; load(); });
    }

    async function cancel(r) {
        const ok = await VCA.confirm({ title: 'Cancel reservation', message: 'Cancel the reservation for “' + r.bookTitle + '”' + (staff ? ' by ' + r.memberName : '') + '?', okLabel: 'Cancel reservation', danger: true });
        if (!ok) return;
        try { await VC.post('/api/reservations/' + r.reservationId + '/cancel'); VCA.toast('Reservation cancelled.'); load(); }
        catch (e) { VCA.handle(e); }
    }

    document.querySelectorAll('#statusGroup [data-status]').forEach((b) => b.addEventListener('click', () => {
        state.status = b.dataset.status; state.page = 0;
        document.querySelectorAll('#statusGroup .btn').forEach((x) => x.classList.toggle('active', x === b));
        load();
    }));
    $('filterForm').addEventListener('submit', (e) => e.preventDefault());

    if (staff) {
        $('btnNew').addEventListener('click', () => { VCA.clearErrors($('newForm')); nMember.clear(); nBook.clear(); VCA.modal('newModal').show(); });
        $('newForm').addEventListener('submit', async (e) => {
            e.preventDefault();
            const f = $('newForm');
            VCA.clearErrors(f);
            try {
                await VCA.busy($('newSave'), VC.post('/api/reservations', { bookId: nBook.get().bookId, memberId: nMember.get().accountId }));
                VCA.modal('newModal').hide();
                VCA.toast('Reservation placed for ' + nMember.get().fullName + '.');
                load();
            } catch (err) { if (err.status === 401) VCA.handle(err); else VCA.showErrors(f, err); }
        });
    }
    load();
})();
