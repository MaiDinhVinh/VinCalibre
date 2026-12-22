/* ADMIN section: accounts and audit activity.
   APIs: GET /api/admin/users (counts via totalElements), GET /api/admin/audit-logs (ADMIN only).
   Audit charts are built from the newest events in the selected range (up to 3 pages of 100). */
(function () {
    'use strict';
    const { $, el, num, fmtDateTime, listEmpty, COLORS, state } = VCD;
    const AUDIT_PAGES = 3;

    async function count(params) {
        const r = await VC.get('/api/admin/users' + VC.query(Object.assign({ size: 1 }, params)));
        return r.totalElements;
    }

    async function loadAccounts() {
        try {
            const [admins, libs, members, active, suspended, inactive] = await Promise.all([
                count({ role: 'ADMIN' }), count({ role: 'LIBRARIAN' }), count({ role: 'MEMBER' }),
                count({ status: 'ACTIVE' }), count({ status: 'SUSPENDED' }), count({ status: 'INACTIVE' })
            ]);
            $('aKpiStaff').textContent = num(admins + libs);
            $('aKpiStaffSub').textContent = admins + ' admin · ' + libs + ' librarian';
            $('aKpiMembers').textContent = num(members);
            $('aKpiInactive').textContent = num(suspended + inactive);
            VCD.doughnut('aRoleChart', ['Admin', 'Librarian'], [admins, libs], [COLORS.black, COLORS.blue]);
            VCD.doughnut('aStatusChart', ['Active', 'Suspended', 'Inactive'], [active, suspended, inactive], [COLORS.green, COLORS.orange, COLORS.gray]);
        } catch (e) { VCD.onError(e); }
    }

    async function loadAudit() {
        try {
            const { items, total } = await VCD.fetchPages('/api/admin/audit-logs', { from: state.from, to: state.to }, AUDIT_PAGES);
            $('aKpiEvents').textContent = num(total);
            $('aSampleNote').textContent = items.length < total
                ? 'Charts use the newest ' + num(items.length) + ' of ' + num(total) + ' events in this range.' : '';

            const byAction = {}, byDay = {};
            items.forEach((a) => {
                byAction[a.action] = (byAction[a.action] || 0) + 1;
                const d = String(a.createdAt).slice(0, 10);
                byDay[d] = (byDay[d] || 0) + 1;
            });
            const actions = Object.entries(byAction).sort((a, b) => b[1] - a[1]);
            $('aKpiTop').textContent = actions.length ? actions[0][0].replace(/_/g, ' ') : '–';
            $('aKpiTopSub').textContent = actions.length ? num(actions[0][1]) + ' events' : ' ';
            VCD.bar('aActionChart', actions.map((a) => a[0].replace(/_/g, ' ')), actions.map((a) => a[1]), COLORS.blue, true);

            const days = Object.keys(byDay).sort();
            VCD.line('aDayChart', days, days.map((d) => byDay[d]), COLORS.blue);

            recent(items);
        } catch (e) { VCD.onError(e); }
    }

    function recent(items) {
        const body = $('aAuditBody');
        const rows = items.slice().sort((a, b) => String(b.createdAt).localeCompare(String(a.createdAt))).slice(0, 10);
        if (!rows.length) {
            body.replaceChildren(el('tr', null, [el('td', { className: 'text-center text-secondary py-4', text: 'No audit events in this range.', attrs: { colspan: 5 } })]));
            return;
        }
        body.replaceChildren(...rows.map((a) => el('tr', null, [
            el('td', { className: 'text-nowrap', text: fmtDateTime(a.createdAt) }),
            el('td', { text: a.actorName || ('#' + a.actorId) }),
            el('td', { className: 'fw-semibold', text: String(a.action).replace(/_/g, ' ') }),
            el('td', { className: 'mono', text: a.entityName + (a.recordId != null ? ' #' + a.recordId : '') }),
            el('td', { className: 'text-secondary small', text: a.changeDetails ? String(a.changeDetails).slice(0, 90) : '' })
        ])));
    }

    const loadRanged = () => loadAudit();
    VCD.sections.ADMIN = { load: () => { loadAccounts(); loadAudit(); }, loadRanged };
})();
