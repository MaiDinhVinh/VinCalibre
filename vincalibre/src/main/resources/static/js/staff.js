/* Staff accounts (admin only). APIs: GET/POST /api/admin/users, PUT /api/admin/users/{id}, PATCH /api/admin/users/{id}/status.
   The server refuses self-deactivation and self-downgrade; those messages are shown as returned. */
(async function () {
    'use strict';
    const me = await VCA.init(['ADMIN']);
    if (!me) return;
    const { $, el, td, btn, badge } = VCA;
    const state = { page: 0, size: 12 };
    let editing = null, target = null, nextStatus = null;

    async function load() {
        const params = { role: $('fRole').value, status: $('fStatus').value, q: $('fQ').value.trim(), page: state.page, size: state.size };
        try { render(await VC.get('/api/admin/users' + VC.query(params))); }
        catch (e) { VCA.tableMessage($('staffBody'), 5, 'Could not load staff accounts.'); VCA.handle(e); }
    }

    function statusMenu(u) {
        const wrap = el('div', { className: 'btn-group' });
        const menu = el('ul', { className: 'dropdown-menu dropdown-menu-end' });
        [['ACTIVE', 'Activate'], ['SUSPENDED', 'Suspend'], ['INACTIVE', 'Deactivate']].forEach(([code, label]) => {
            const b = el('button', { className: 'dropdown-item', text: label, attrs: { type: 'button' } });
            if (u.accountStatus === code) b.classList.add('disabled');
            b.addEventListener('click', () => openStatus(u, code, label));
            menu.appendChild(el('li', null, [b]));
        });
        wrap.append(el('button', { className: 'btn btn-outline-dark dropdown-toggle', text: 'Status', attrs: { type: 'button', 'data-bs-toggle': 'dropdown', 'aria-expanded': 'false' } }), menu);
        return wrap;
    }

    function render(res) {
        const body = $('staffBody');
        if (!res.content.length) { VCA.tableMessage(body, 5, 'No accounts match.'); VCA.pager($('staffPager'), null); return; }
        body.replaceChildren(...res.content.map((u) => {
            const who = el('div', null, [el('div', { className: 'fw-semibold', text: u.fullName + (u.accountId === me.accountId ? ' (you)' : '') }),
                el('small', { className: 'text-secondary', text: u.email + ' · #' + u.accountId })]);
            return el('tr', null, [td(who), td(badge(VCA.label(u.role), u.role === 'ADMIN' ? 'blue' : 'gray')),
                td(VCA.fmtDate(u.membershipDate), 'text-nowrap'), td(badge(u.accountStatus, VCA.statusKind(u.accountStatus))),
                el('td', { className: 'vc-actions' }, [btn('Edit', 'btn-outline-dark', () => openForm(u), 'pencil'), document.createTextNode(' '), statusMenu(u)])]);
        }));
        VCA.pager($('staffPager'), res, (p) => { state.page = p; load(); });
    }

    function openForm(u) {
        editing = u || null;
        const f = $('staffForm');
        VCA.clearErrors(f); f.reset();
        $('staffModalTitle').textContent = u ? 'Edit staff account' : 'New staff account';
        $('passwordField').classList.toggle('d-none', !!u);
        $('sRole').value = u ? u.role : $('fRole').value;
        if (u) { $('sName').value = u.fullName; $('sEmail').value = u.email; }
        VCA.modal('staffModal').show();
    }
    $('staffForm').addEventListener('submit', async (e) => {
        e.preventDefault();
        const f = $('staffForm');
        VCA.clearErrors(f);
        const base = { fullName: $('sName').value.trim(), email: $('sEmail').value.trim(), role: $('sRole').value };
        try {
            if (editing) await VCA.busy($('staffSave'), VC.put('/api/admin/users/' + editing.accountId, base));
            else await VCA.busy($('staffSave'), VC.post('/api/admin/users', Object.assign(base, { password: $('sPassword').value })));
            VCA.modal('staffModal').hide();
            VCA.toast(editing ? 'Account updated.' : 'Staff account created.');
            if ($('fRole').value !== base.role) $('fRole').value = base.role;
            load();
        } catch (err) { if (err.status === 401) VCA.handle(err); else VCA.showErrors(f, err); }
    });

    function openStatus(u, code, label) {
        target = u; nextStatus = code;
        VCA.clearErrors($('statusForm')); $('tReason').value = '';
        $('statusModalTitle').textContent = label + ' account';
        const effect = { ACTIVE: 'The account can sign in again.', SUSPENDED: 'The account cannot sign in until reactivated.', INACTIVE: 'The account is closed. Its history stays in the audit log.' }[code];
        $('statusText').textContent = u.fullName + ' (' + u.email + '). ' + effect;
        $('statusSave').className = 'btn ' + (code === 'ACTIVE' ? 'btn-dark' : 'btn-danger');
        VCA.modal('statusModal').show();
    }
    $('statusForm').addEventListener('submit', async (e) => {
        e.preventDefault();
        const f = $('statusForm');
        VCA.clearErrors(f);
        try {
            await VCA.busy($('statusSave'), VC.patch('/api/admin/users/' + target.accountId + '/status', { accountStatus: nextStatus, reason: $('tReason').value.trim() || null }));
            VCA.modal('statusModal').hide();
            VCA.toast(target.fullName + ' is now ' + VCA.label(nextStatus).toLowerCase() + '.');
            load();
        } catch (err) { if (err.status === 401) VCA.handle(err); else VCA.showErrors(f, err); }
    });

    $('btnNew').addEventListener('click', () => openForm(null));
    const reload = () => { state.page = 0; load(); };
    $('filterForm').addEventListener('submit', (e) => { e.preventDefault(); reload(); });
    $('fQ').addEventListener('input', VCA.debounce(reload, 300));
    $('fRole').addEventListener('change', reload);
    $('fStatus').addEventListener('change', reload);
    load();
})();
