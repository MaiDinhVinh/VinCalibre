/* Catalog page. APIs: GET /api/books (all roles), GET /api/books/{id}, /copies and /reservations (staff UI),
   POST/PUT/DELETE /api/books, /api/authors, /api/categories (staff), POST /api/reservations (member). */
(async function () {
    'use strict';
    const me = await VCA.init();
    if (!me) return;
    const { $, el, td, btn, badge } = Object.assign({}, VCA, { td: VCA.td, btn: VCA.btn, badge: VCA.badge });
    const staff = VCA.isStaff();
    const isMember = me.role === 'MEMBER';

    const state = { page: 0, size: 12 };
    let categories = [];

    /* ---------- categories (filter + form) ---------- */
    async function loadCategories() {
        try {
            categories = await VC.get('/api/categories');
            const fill = (select, first) => {
                const keep = select.value;
                select.replaceChildren(...(first ? [el('option', { text: first, attrs: { value: '' } })] : []),
                    ...categories.map((c) => el('option', { text: c.name, attrs: { value: c.categoryId } })));
                select.value = keep;
            };
            fill($('fCategory'), 'All categories');
            if (staff) fill($('bCategory'), null);
        } catch (e) { VCA.handle(e); }
    }

    /* ---------- book list ---------- */
    async function loadBooks() {
        const [sortBy, sortDir] = $('fSort').value.split('|');
        const params = {
            q: $('fQ').value.trim(), categoryId: $('fCategory').value,
            availableOnly: $('fAvailable').checked ? true : '',
            includeInactive: staff && $('fInactive') && $('fInactive').checked ? true : '',
            sortBy, sortDir, page: state.page, size: state.size
        };
        try {
            const res = await VC.get('/api/books' + VC.query(params));
            renderBooks(res);
        } catch (e) { VCA.tableMessage($('bookBody'), 6, 'Could not load books.'); VCA.handle(e); }
    }

    function renderBooks(res) {
        const body = $('bookBody');
        if (!res.content.length) { VCA.tableMessage(body, 6, 'No books match your search.'); VCA.pager($('bookPager'), null); return; }
        body.replaceChildren(...res.content.map((b) => {
            const titleCell = el('div', null, [
                el('div', { className: 'fw-semibold', text: b.title }),
                el('small', { className: 'text-secondary', text: (b.authors || []).map((a) => a.authorName).join(', ') })
            ]);
            if (!b.active) titleCell.firstChild.appendChild(document.createTextNode(' '));
            if (!b.active) titleCell.firstChild.appendChild(badge('Inactive', 'gray'));
            const avail = el('span', { className: b.availableCopies > 0 ? 'fw-semibold' : 'text-secondary', text: b.availableCopies + ' / ' + b.totalCopies });
            const actions = el('td', { className: 'vc-actions' });
            actions.appendChild(btn('View', 'btn-outline-dark', () => openDetail(b.bookId), 'eye'));
            if (staff) {
                actions.append(' ', btn('Edit', 'btn-outline-dark', () => openBookForm(b), 'pencil'),
                    ' ', btn('Delete', 'btn-outline-danger', () => removeBook(b), 'trash'));
            } else if (isMember && b.active && b.availableCopies === 0) {
                actions.append(' ', btn('Reserve', 'btn-dark', () => reserve(b), 'bookmark-plus'));
            }
            return el('tr', null, [td(titleCell), td(b.isbn || '—', 'text-nowrap'), td(b.categoryName || '—'),
                td(b.publicationYear || '—'), td(avail, 'text-center'), actions]);
        }));
        VCA.pager($('bookPager'), res, (p) => { state.page = p; loadBooks(); window.scrollTo({ top: 0, behavior: 'smooth' }); });
    }

    function bindFilters() {
        const reload = () => { state.page = 0; loadBooks(); };
        $('filterForm').addEventListener('submit', (e) => { e.preventDefault(); reload(); });
        $('fQ').addEventListener('input', VCA.debounce(reload, 300));
        ['fCategory', 'fSort', 'fAvailable', 'fInactive'].forEach((id) => $(id) && $(id).addEventListener('change', reload));
    }

    /* ---------- member: reserve ---------- */
    async function reserve(b) {
        const ok = await VCA.confirm({ title: 'Reserve this title', message: 'Place a reservation for “' + b.title + '”? You will be offered the first returned copy.', okLabel: 'Reserve' });
        if (!ok) return;
        try {
            await VC.post('/api/reservations', { bookId: b.bookId });
            VCA.toast('Reservation placed for “' + b.title + '”.');
            bootstrap.Modal.getInstance($('detailModal'))?.hide();
        } catch (e) { VCA.handle(e); }
    }

    /* ---------- detail ---------- */
    async function openDetail(id) {
        const body = $('detailBody'), foot = $('detailFooter');
        body.replaceChildren(el('div', { className: 'vc-spinner-row', text: 'Loading…' }));
        foot.replaceChildren();
        VCA.modal('detailModal').show();
        try {
            const b = await VC.get('/api/books/' + id);
            $('detailTitle').textContent = b.title;
            const dl = el('dl', { className: 'vc-dl' });
            [['Authors', (b.authors || []).map((a) => a.authorName).join(', ') || '—'], ['ISBN', b.isbn || '—'],
                ['Category', b.categoryName || '—'], ['Published', b.publicationYear || '—']]
                .forEach(([k, v]) => { dl.appendChild(el('dt', { text: k })); dl.appendChild(el('dd', { text: v })); });
            dl.appendChild(el('dt', { text: 'Status' }));
            dl.appendChild(el('dd', null, [badge(b.active ? 'Active' : 'Inactive', b.active ? 'green' : 'gray')]));
            const stats = el('div', { className: 'row text-center g-2 my-3' }, [
                ['Available', b.availableCopies, 'green'], ['On loan', b.onLoanCopies, 'blue'], ['Total copies', b.totalCopies, 'gray'], ['Reservations', b.pendingReservations, 'orange']
            ].map(([label, v, kind]) => el('div', { className: 'col-6 col-md-3' }, [el('div', { className: 'border p-2' }, [
                el('div', { className: 'fs-4 fw-light', text: v }), el('div', null, [badge(label, kind)])])])));
            body.replaceChildren(dl, stats);

            if (isMember) {
                if (b.active && b.availableCopies === 0) {
                    foot.appendChild(btn('Reserve this title', 'btn-dark', () => reserve(b), 'bookmark-plus'));
                } else if (b.active) {
                    foot.appendChild(el('span', { className: 'me-auto text-secondary', text: 'Copies are available. Ask a librarian to borrow one.' }));
                }
            }
            if (staff) await staffDetail(b, body);
        } catch (e) { body.replaceChildren(el('div', { className: 'text-danger', text: 'Could not load this book.' })); VCA.handle(e); }
    }

    async function staffDetail(b, body) {
        const [copies, queue] = await Promise.all([VC.get('/api/books/' + b.bookId + '/copies'), VC.get('/api/books/' + b.bookId + '/reservations')]);
        const ct = el('table', { className: 'table vc-table table-sm align-middle mb-3' }, [
            el('thead', null, [el('tr', null, ['Inventory code', 'Shelf', 'Status'].map((h) => el('th', { text: h, attrs: { scope: 'col' } })))]),
            el('tbody', null, copies.length ? copies.map((c) => el('tr', null, [td(c.inventoryCode), td(c.shelfLocation || '—'),
                td(badge(VCA.label(c.availabilityStatus), VCA.statusKind(c.availabilityStatus)))]))
                : [el('tr', null, [el('td', { className: 'vc-table-empty', text: 'No copies registered.', attrs: { colspan: 3 } })])])
        ]);
        const qt = el('ol', { className: 'mb-0 ps-3' }, queue.length ? queue.map((r) => el('li', { text: r.memberName + ' — ' + VCA.fmtDateTime(r.createdAt) }))
            : [el('li', { className: 'list-unstyled ms-n3 text-secondary', text: 'No pending reservations.' })]);
        body.append(el('div', { className: 'vc-bar', text: 'Copies (' + copies.length + ')' }), ct,
            el('div', { className: 'vc-bar', text: 'Reservation queue (oldest first)' }), el('div', { className: 'pt-2' }, [qt]));
    }

    /* ---------- staff: book form ---------- */
    let editing = null;
    let chosenAuthors = [];
    let authorPicker = null;

    function renderChips() {
        const box = $('bAuthorChips');
        box.replaceChildren(...chosenAuthors.map((a) => {
            const chip = el('span', { className: 'vc-chosen mt-0 py-1' }, [el('span', { text: a.authorName }),
                el('button', { className: 'btn-close btn-sm', attrs: { type: 'button', 'aria-label': 'Remove ' + a.authorName } })]);
            chip.lastChild.addEventListener('click', () => { chosenAuthors = chosenAuthors.filter((x) => x.authorId !== a.authorId); renderChips(); });
            return chip;
        }));
        $('bAuthorIds').value = chosenAuthors.map((a) => a.authorId).join(',');
    }

    function initAuthorPicker() {
        authorPicker = VCA.picker({
            input: $('bAuthorSearch'), list: $('bAuthorList'), chosen: $('bAuthorChosen'),
            search: async (text) => {
                const res = await VC.get('/api/authors' + VC.query({ q: text, size: 8 }));
                const items = res.content;
                if (!items.some((a) => a.authorName.toLowerCase() === text.toLowerCase())) items.push({ create: true, authorName: text });
                return items;
            },
            render: (it) => (it.create ? { title: 'Create author “' + it.authorName + '”', sub: 'New author' } : { title: it.authorName, sub: '#' + it.authorId }),
            onPick: async (it) => {
                if (!it) return;
                try {
                    const a = it.create ? await VC.post('/api/authors', { authorName: it.authorName }) : it;
                    if (!chosenAuthors.some((x) => x.authorId === a.authorId)) chosenAuthors.push({ authorId: a.authorId, authorName: a.authorName });
                    renderChips();
                } catch (e) { VCA.handle(e); }
                authorPicker.clear();
            }
        });
    }

    function openBookForm(book) {
        editing = book || null;
        const f = $('bookForm');
        VCA.clearErrors(f);
        f.reset();
        $('bookModalTitle').textContent = book ? 'Edit book' : 'New book';
        $('bTitle').value = book ? book.title : '';
        $('bIsbn').value = book && book.isbn ? book.isbn : '';
        $('bYear').value = book && book.publicationYear ? book.publicationYear : '';
        if (book && book.categoryId) $('bCategory').value = book.categoryId;
        $('bActive').checked = book ? book.active : true;
        chosenAuthors = book ? (book.authors || []).map((a) => ({ authorId: a.authorId, authorName: a.authorName })) : [];
        renderChips();
        VCA.modal('bookModal').show();
    }

    function bookPayload(overrides) {
        const year = $('bYear').value.trim();
        const isbn = $('bIsbn').value.trim();
        return Object.assign({
            isbn: isbn || null, title: $('bTitle').value.trim(), publicationYear: year ? Number(year) : null,
            categoryId: $('bCategory').value ? Number($('bCategory').value) : null,
            active: $('bActive').checked, authorIds: chosenAuthors.map((a) => a.authorId)
        }, overrides || {});
    }

    async function saveBook(e) {
        e.preventDefault();
        const f = $('bookForm');
        VCA.clearErrors(f);
        try {
            await VCA.busy($('bookSave'), editing ? VC.put('/api/books/' + editing.bookId, bookPayload()) : VC.post('/api/books', bookPayload()));
            VCA.modal('bookModal').hide();
            VCA.toast(editing ? 'Book updated.' : 'Book created.');
            loadBooks();
        } catch (err) { if (err.status === 401) VCA.handle(err); else VCA.showErrors(f, err); }
    }

    async function removeBook(b) {
        const ok = await VCA.confirm({ title: 'Delete book', message: 'Delete “' + b.title + '”? This cannot be undone.', okLabel: 'Delete', danger: true });
        if (!ok) return;
        try {
            await VC.del('/api/books/' + b.bookId);
            VCA.toast('Book deleted.');
            loadBooks();
        } catch (e) {
            if (e.status === 409) {
                const inactive = await VCA.confirm({ title: 'Cannot delete', message: (e.message || 'This book is referenced by loan history.') + ' Mark it inactive instead?', okLabel: 'Mark inactive' });
                if (inactive) {
                    try {
                        await VC.put('/api/books/' + b.bookId, { isbn: b.isbn || null, title: b.title, publicationYear: b.publicationYear || null,
                            categoryId: b.categoryId, active: false, authorIds: (b.authors || []).map((a) => a.authorId) });
                        VCA.toast('Book marked inactive.');
                        loadBooks();
                    } catch (e2) { VCA.handle(e2); }
                }
            } else VCA.handle(e);
        }
    }

    /* ---------- staff: authors manager ---------- */
    const authors = { page: 0, q: '' };
    async function loadAuthors() {
        try {
            const res = await VC.get('/api/authors' + VC.query({ q: authors.q, page: authors.page, size: 8 }));
            const body = $('authorBody');
            if (!res.content.length) VCA.tableMessage(body, 2, 'No authors found.');
            else body.replaceChildren(...res.content.map((a) => el('tr', null, [td(a.authorName),
                el('td', { className: 'vc-actions' }, [btn('Rename', 'btn-outline-dark', () => editAuthor(a), 'pencil'), document.createTextNode(' '),
                    btn('Delete', 'btn-outline-danger', () => deleteAuthor(a), 'trash')])])));
            VCA.pager($('authorPager'), res, (p) => { authors.page = p; loadAuthors(); });
        } catch (e) { VCA.handle(e); }
    }
    function editAuthor(a) { $('aId').value = a.authorId; $('aName').value = a.authorName; $('aSave').textContent = 'Save'; $('aCancel').classList.remove('d-none'); $('aName').focus(); }
    function resetAuthorForm() { $('aId').value = ''; $('aName').value = ''; $('aSave').textContent = 'Add author'; $('aCancel').classList.add('d-none'); $('aAlert').classList.add('d-none'); }
    async function deleteAuthor(a) {
        if (!(await VCA.confirm({ title: 'Delete author', message: 'Delete “' + a.authorName + '”?', okLabel: 'Delete', danger: true }))) return;
        try { await VC.del('/api/authors/' + a.authorId); VCA.toast('Author deleted.'); loadAuthors(); }
        catch (e) { if (e.status === 409) { $('aAlert').textContent = e.message; $('aAlert').classList.remove('d-none'); } else VCA.handle(e); }
    }

    /* ---------- staff: categories manager ---------- */
    function renderCategories() {
        const body = $('categoryBody');
        if (!categories.length) { VCA.tableMessage(body, 3, 'No categories yet.'); return; }
        body.replaceChildren(...categories.map((c) => el('tr', null, [td(c.name, 'fw-semibold'), td(c.description || '—', 'text-secondary'),
            el('td', { className: 'vc-actions' }, [btn('Edit', 'btn-outline-dark', () => editCategory(c), 'pencil'), document.createTextNode(' '),
                btn('Delete', 'btn-outline-danger', () => deleteCategory(c), 'trash')])])));
    }
    function editCategory(c) { $('cId').value = c.categoryId; $('cName').value = c.name; $('cDesc').value = c.description || ''; $('cSave').textContent = 'Save'; $('cCancel').classList.remove('d-none'); $('cName').focus(); }
    function resetCategoryForm() { $('cId').value = ''; $('cName').value = ''; $('cDesc').value = ''; $('cSave').textContent = 'Add'; $('cCancel').classList.add('d-none'); VCA.clearErrors($('categoryForm')); $('cAlert').classList.add('d-none'); }
    async function deleteCategory(c) {
        if (!(await VCA.confirm({ title: 'Delete category', message: 'Delete “' + c.name + '”?', okLabel: 'Delete', danger: true }))) return;
        try { await VC.del('/api/categories/' + c.categoryId); VCA.toast('Category deleted.'); await loadCategories(); renderCategories(); }
        catch (e) { if (e.status === 409) { $('cAlert').textContent = e.message; $('cAlert').classList.remove('d-none'); } else VCA.handle(e); }
    }

    function bindStaff() {
        initAuthorPicker();
        $('btnNewBook').addEventListener('click', () => openBookForm(null));
        $('bookForm').addEventListener('submit', saveBook);

        $('btnAuthors').addEventListener('click', () => { resetAuthorForm(); authors.page = 0; authors.q = ''; $('aSearch').value = ''; VCA.modal('authorsModal').show(); loadAuthors(); });
        $('aSearch').addEventListener('input', VCA.debounce(() => { authors.q = $('aSearch').value.trim(); authors.page = 0; loadAuthors(); }, 300));
        $('aCancel').addEventListener('click', resetAuthorForm);
        $('authorForm').addEventListener('submit', async (e) => {
            e.preventDefault();
            VCA.clearErrors($('authorForm'));
            const id = $('aId').value, payload = { authorName: $('aName').value.trim() };
            try {
                if (id) await VC.put('/api/authors/' + id, payload); else await VC.post('/api/authors', payload);
                VCA.toast(id ? 'Author renamed.' : 'Author added.');
                resetAuthorForm(); loadAuthors();
            } catch (err) { if (err.status === 401) VCA.handle(err); else { $('aAlert').textContent = (err.body && err.body.fieldErrors && Object.values(err.body.fieldErrors)[0]) || err.message; $('aAlert').classList.remove('d-none'); } }
        });

        $('btnCategories').addEventListener('click', () => { resetCategoryForm(); renderCategories(); VCA.modal('categoriesModal').show(); });
        $('cCancel').addEventListener('click', resetCategoryForm);
        $('categoryForm').addEventListener('submit', async (e) => {
            e.preventDefault();
            const f = $('categoryForm');
            VCA.clearErrors(f);
            const id = $('cId').value, payload = { name: $('cName').value.trim(), description: $('cDesc').value.trim() || null };
            try {
                if (id) await VC.put('/api/categories/' + id, payload); else await VC.post('/api/categories', payload);
                VCA.toast(id ? 'Category updated.' : 'Category added.');
                resetCategoryForm(); await loadCategories(); renderCategories();
            } catch (err) { if (err.status === 401) VCA.handle(err); else { $('cAlert').textContent = (err.body && err.body.fieldErrors && Object.values(err.body.fieldErrors)[0]) || err.message; $('cAlert').classList.remove('d-none'); } }
        });
    }

    /* ---------- start ---------- */
    const q = VCA.params().get('q');
    if (q) $('fQ').value = q;
    bindFilters();
    if (staff) bindStaff();
    await loadCategories();
    loadBooks();
})();
