/* Dashboard bootstrap: auth gate, role sections, shared period controls.
   The server only renders the sections the account role may use (MEMBER -> Member; LIBRARIAN -> Librarian;
   ADMIN -> Librarian + Admin), and the /api/** endpoints enforce the same rules. This script just
   switches between the sections that are present in the page. */
(function () {
    'use strict';
    const { $, state } = VCD;
    let current = null;
    const loaded = new Set();

    async function init() {
        let me;
        try {
            me = await VC.get('/api/auth/me');
        } catch (e) {
            if (e.status === 401) { window.location.replace('/login'); return; }
            VCD.alert('danger', 'Could not reach the server: ' + e.message);
            return;
        }
        $('vcUserName').textContent = me.fullName;
        const badge = $('vcUserRole');
        badge.textContent = me.role;
        badge.classList.remove('d-none');
        $('vcLogout').addEventListener('click', async () => {
            try { await VC.post('/api/auth/logout'); } catch (e) { /* ignore */ }
            window.location.replace('/login');
        });

        const sections = Array.from(document.querySelectorAll('[data-role-section]')).map((n) => n.dataset.roleSection);
        if (!sections.length) { VCD.alert('warning', 'Your account role cannot use the dashboard.'); return; }

        $('dashboardContent').classList.remove('d-none');
        document.querySelectorAll('[data-role-tab]').forEach((b) => b.addEventListener('click', () => show(b.dataset.roleTab)));
        $('roleTabs')?.classList.toggle('d-none', sections.length < 2);
        bindPeriod();
        $('refreshAll').addEventListener('click', () => { VCD.clearAlert(); VCD.sections[current].load(); });
        show(sections.includes(me.role) ? me.role : sections[0]);
    }

    function show(role) {
        current = role;
        document.querySelectorAll('[data-role-tab]').forEach((b) => b.classList.toggle('active', b.dataset.roleTab === role));
        document.querySelectorAll('[data-role-section]').forEach((s) => s.classList.toggle('d-none', s.dataset.roleSection !== role));
        $('periodBar')?.classList.toggle('d-none', role === 'MEMBER');
        $('granularityGroup')?.classList.toggle('d-none', role !== 'LIBRARIAN');
        VCD.clearAlert();
        if (!loaded.has(role)) { loaded.add(role); VCD.sections[role].load(); }
        else if (VCD.sections[role].loadRanged) VCD.sections[role].loadRanged();   // pick up a range changed elsewhere
        // Chart.js sizes canvases while hidden as 0: resize those of the section just shown.
        requestAnimationFrame(() => Object.values(VCD.charts).forEach((c) => c.resize()));
    }

    function setGranularity(g) {
        state.granularity = g;
        document.querySelectorAll('[data-granularity]').forEach((b) => b.classList.toggle('active', b.dataset.granularity === g));
        const r = VCD.defaultRange(g);
        state.from = r.from; state.to = r.to;
        $('fromDate').value = r.from; $('toDate').value = r.to;
    }

    function bindPeriod() {
        if (!$('rangeForm')) return;   // member-only page has no period controls
        setGranularity('MONTHLY');
        document.querySelectorAll('[data-granularity]').forEach((b) => b.addEventListener('click', () => {
            setGranularity(b.dataset.granularity);
            VCD.sections[current].loadRanged && VCD.sections[current].loadRanged();
        }));
        $('rangeForm').addEventListener('submit', (e) => {
            e.preventDefault();
            const from = $('fromDate').value, to = $('toDate').value;
            if (from && to && from > to) { VCD.alert('warning', 'The "From" date must not be after the "To" date.'); return; }
            VCD.clearAlert();
            state.from = from; state.to = to;
            VCD.sections[current].loadRanged && VCD.sections[current].loadRanged();
        });
    }

    init();
})();
