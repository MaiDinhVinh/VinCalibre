/* Audit log (admin only): GET /api/admin/audit-logs with filters actorId, action, entityName, recordId, from, to. */
(async function () {
    'use strict';
    const me = await VCA.init(['ADMIN']);
    if (!me) return;
    const { $, el, td, badge } = VCA;
    const state = { page: 0, size: 20 };

    const actor = VCA.picker({
        input: $('fActorSearch'), list: $('fActorList'), chosen: $('fActorChosen'),
        search: (t) => VC.get('/api/admin/users' + VC.query({ q: t, size: 8 })).then((r) => r.content),
        byId: (id) => VC.get('/api/admin/users' + VC.query({ size: 100 })).then((r) => r.content.find((u) => String(u.accountId) === String(id))),
        render: (u) => ({ title: u.fullName, sub: u.email + ' · ' + VCA.label(u.role) + ' · #' + u.accountId }),
        onPick: () => reload()
    });

    function details(text) {
        if (!text) return td('—', 'text-secondary');
        let shown = text;
        try {
            const o = JSON.parse(text);
            if (o && typeof o === 'object') shown = Object.entries(o).map(([k, v]) => k + ': ' + (v !== null && typeof v === 'object' ? JSON.stringify(v) : v)).join(' · ');
        } catch (e) { /* plain text */ }
        return td(el('span', { className: 'vc-clip', text: shown, attrs: { title: shown } }));
    }

    async function load() {
        const from = $('fFrom').value, to = $('fTo').value;
        const err = $('filterError');
        if (from && to && from > to) { err.textContent = 'The start date must be on or before the end date.'; err.classList.remove('d-none'); return; }
        err.classList.add('d-none');
        const params = { actorId: actor.get() ? actor.get().accountId : '', action: $('fAction').value.trim(), entityName: $('fEntity').value.trim(),
            recordId: $('fRecord').value, from, to, page: state.page, size: state.size };
        try { render(await VC.get('/api/admin/audit-logs' + VC.query(params))); }
        catch (e) { VCA.tableMessage($('auditBody'), 5, 'Could not load the audit log.'); VCA.handle(e); }
    }

    function render(res) {
        const body = $('auditBody');
        if (!res.content.length) { VCA.tableMessage(body, 5, 'No audit entries match these filters.'); VCA.pager($('auditPager'), null); return; }
        body.replaceChildren(...res.content.map((a) => {
            const who = a.actorName ? el('div', null, [el('div', { className: 'fw-semibold', text: a.actorName }), el('small', { className: 'text-secondary', text: a.actorEmail || '' })])
                : el('span', { className: 'text-secondary', text: 'System' });
            return el('tr', null, [td(VCA.fmtDateTime(a.createdAt), 'text-nowrap'), td(who), td(badge(VCA.label(a.action), 'gray')),
                td(a.entityName + ' #' + a.recordId, 'text-nowrap'), details(a.changeDetails)]);
        }));
        VCA.pager($('auditPager'), res, (p) => { state.page = p; load(); });
    }

    const reload = () => { state.page = 0; load(); };
    $('filterForm').addEventListener('submit', (e) => { e.preventDefault(); reload(); });
    ['fAction', 'fEntity', 'fRecord'].forEach((id) => $(id).addEventListener('input', VCA.debounce(reload, 350)));
    ['fFrom', 'fTo'].forEach((id) => $(id).addEventListener('change', reload));
    $('fReset').addEventListener('click', () => { $('filterForm').reset(); actor.clear(); reload(); });
    load();
})();
