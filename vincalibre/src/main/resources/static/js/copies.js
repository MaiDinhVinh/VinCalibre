/* Copies page (staff). APIs: GET/POST /api/copies, PUT /api/copies/{id}, PATCH /api/copies/{id}/status,
   GET /api/books and /api/books/{id} for the book picker. */
(async function () {
    'use strict';
    const me = await VCA.init(['LIBRARIAN', 'ADMIN']);
    if (!me) return;
    const { $, el, td, btn, badge } = VCA;
    const state = { page: 0, size: 15 };
    let editing = null;

    const bookSearch = (text) => VC.get('/api/books' + VC.query({ q: text, size: 8, includeInactive: true })).then((r) => r.content);
    const bookRender = (b) => ({ title: b.title, sub: (b.isbn || 'no ISBN') + ' · #' + b.bookId });
    const bookById = (id) => VC.get('/api/books/' + id);

    const filterBook = VCA.picker({ input: $('fBookSearch'), list: $('fBookList'), chosen: $('fBookChosen'),
        search: bookSearch, byId: bookById, render: bookRender, onPick: () => { state.page = 0; load(); } });
    const formBook = VCA.picker({ input: $('cBookSearch'), list: $('cBookList'), chosen: $('cBookChosen'),
        search: bookSearch, byId: bookById, render: bookRender, onPick: (b) => { $('cBookId').value = b ? b.bookId : ''; } });

    /* ---------- list ---------- */
    async function load() {
        const book = filterBook.get();
        const params = { inventoryCode: $('fCode').value.trim(), bookId: book ? book.bookId : '', copyStatus: $('fStatus').value,
            availableOnly: $('fAvailable').checked ? true : '', page: state.page, size: state.size };
        try {
            render(await VC.get('/api/copies' + VC.query(params)));
        } catch (e) { VCA.tableMessage($('copyBody'), 5, 'Could not load copies.'); VCA.handle(e); }
    }

    function statusMenu(c) {
        const wrap = el('div', { className: 'btn-group' });
        const toggle = el('button', { className: 'btn btn-outline-dark dropdown-toggle', attrs: { type: 'button', 'data-bs-toggle': 'dropdown', 'aria-expanded': 'false' }, text: 'Status' });
        const menu = el('ul', { className: 'dropdown-menu dropdown-menu-end' });
        [['IN_SERVICE', 'Mark in service'], ['LOST', 'Mark lost'], ['WITHDRAWN', 'Withdraw']].forEach(([code, label]) => {
            const b = el('button', { className: 'dropdown-item', text: label, attrs: { type: 'button' } });
            if (c.copyStatus === code) b.classList.add('disabled');
            b.addEventListener('click', () => changeStatus(c, code, label));
            menu.appendChild(el('li', null, [b]));
        });
        wrap.append(toggle, menu);
        return wrap;
    }

    function render(res) {
        const body = $('copyBody');
        if (!res.content.length) { VCA.tableMessage(body, 5, 'No copies match these filters.'); VCA.pager($('copyPager'), null); return; }
        body.replaceChildren(...res.content.map((c) => el('tr', null, [
            td(c.inventoryCode, 'fw-semibold text-nowrap'), td(c.bookTitle), td(c.shelfLocation || '—'),
            td(badge(VCA.label(c.availabilityStatus), VCA.statusKind(c.availabilityStatus))),
            el('td', { className: 'vc-actions' }, [btn('Edit', 'btn-outline-dark', () => openForm(c), 'pencil'), document.createTextNode(' '), statusMenu(c)])
        ])));
        VCA.pager($('copyPager'), res, (p) => { state.page = p; load(); });
    }

    async function changeStatus(c, code, label) {
        const ok = await VCA.confirm({ title: label, message: label + ' for copy ' + c.inventoryCode + ' (' + c.bookTitle + ')?', okLabel: 'Confirm', danger: code !== 'IN_SERVICE' });
        if (!ok) return;
        try { await VC.patch('/api/copies/' + c.copyId + '/status', { copyStatus: code }); VCA.toast('Copy ' + c.inventoryCode + ' updated.'); load(); }
        catch (e) { VCA.handle(e); }
    }

    /* ---------- form ---------- */
    function openForm(copy) {
        editing = copy || null;
        const f = $('copyForm');
        VCA.clearErrors(f); f.reset(); formBook.clear();
        $('copyModalTitle').textContent = copy ? 'Edit copy' : 'New copy';
        $('bookField').classList.toggle('d-none', !!copy);
        $('bookReadonly').classList.toggle('d-none', !copy);
        if (copy) { $('bookReadonlyText').textContent = copy.bookTitle; $('cCode').value = copy.inventoryCode; $('cShelf').value = copy.shelfLocation || ''; }
        VCA.modal('copyModal').show();
    }

    $('copyForm').addEventListener('submit', async (e) => {
        e.preventDefault();
        const f = $('copyForm');
        VCA.clearErrors(f);
        const shelf = $('cShelf').value.trim() || null, code = $('cCode').value.trim();
        try {
            if (editing) await VCA.busy($('copySave'), VC.put('/api/copies/' + editing.copyId, { inventoryCode: code, shelfLocation: shelf }));
            else await VCA.busy($('copySave'), VC.post('/api/copies', { bookId: $('cBookId').value ? Number($('cBookId').value) : null, inventoryCode: code, shelfLocation: shelf }));
            VCA.modal('copyModal').hide();
            VCA.toast(editing ? 'Copy updated.' : 'Copy registered.');
            load();
        } catch (err) { if (err.status === 401) VCA.handle(err); else VCA.showErrors(f, err); }
    });

    $('btnNewCopy').addEventListener('click', () => openForm(null));
    $('filterForm').addEventListener('submit', (e) => { e.preventDefault(); state.page = 0; load(); });
    const reload = () => { state.page = 0; load(); };
    $('fCode').addEventListener('input', VCA.debounce(reload, 300));
    ['fStatus', 'fAvailable'].forEach((id) => $(id).addEventListener('change', reload));
    load();
})();
