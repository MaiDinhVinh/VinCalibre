/* LIBRARIAN section: circulation, availability and reservations.
   APIs: /api/reports/{summary,borrowing-stats,popular-books,overdue,reservations}, GET /api/loans, GET /api/reservations
   (all staff-only). */
(function () {
    'use strict';
    const { $, el, num, pct, fmtDate, daysUntil, listEmpty, COLORS, state } = VCD;
    const SERIES = { totalCheckouts: ['Checkouts', COLORS.blue], totalReturns: ['Returns', COLORS.teal], lateReturns: ['Late returns', COLORS.orange] };
    let series = 'totalCheckouts';
    let stats = [];
    let bound = false;

    function bind() {
        if (bound) return; bound = true;
        document.querySelectorAll('[data-series]').forEach((b) => b.addEventListener('click', () => {
            series = b.dataset.series;
            document.querySelectorAll('[data-series]').forEach((x) => x.classList.toggle('active', x === b));
            drawBorrowing();
        }));
        document.querySelectorAll('#sec-LIBRARIAN .vc-kpi[data-target]').forEach((k) => k.addEventListener('click', () => {
            document.querySelectorAll('#sec-LIBRARIAN .vc-kpi').forEach((x) => x.classList.toggle('active', x === k));
            $(k.dataset.target).scrollIntoView({ behavior: 'smooth', block: 'start' });
        }));
    }

    function exportLinks() {
        const q = (extra) => VC.query(Object.assign({ from: state.from, to: state.to }, extra));
        $('exportBorrowing').href = '/api/reports/borrowing-stats/export' + q({ granularity: state.granularity });
        $('exportPopular').href = '/api/reports/popular-books/export' + q({ limit: 50 });
        $('exportReservations').href = '/api/reports/reservations/export' + q({});
        $('exportOverdue').href = '/api/reports/overdue/export';   // current state, not date-filtered
    }

    function load() { bind(); loadSummary(); loadOverdue(); loadDueSoon(); loadRanged(); }
    function loadRanged() { bind(); exportLinks(); loadBorrowing(); loadPopular(); loadReservations(); }

    async function loadSummary() {
        try {
            const s = await VC.get('/api/reports/summary');
            $('kpiActiveLoans').textContent = num(s.activeLoans);
            $('kpiActiveLoansSub').textContent = 'of ' + num(s.totalCopies) + ' copies';
            $('kpiOverdue').textContent = num(s.overdueLoans);
            $('kpiOverdueSub').textContent = pct(s.overdueLoans, s.activeLoans) + ' of active loans';
            $('kpiOverdueSub').classList.toggle('down', s.overdueLoans > 0);
            $('kpiAvailable').textContent = num(s.availableCopies);
            $('kpiAvailableSub').textContent = pct(s.availableCopies, s.totalCopies) + ' of all copies';
            $('kpiPending').textContent = num(s.pendingReservations);
            $('kpiMembers').textContent = num(s.activeMembers);
            $('kpiMembersSub').textContent = 'of ' + num(s.totalMembers) + ' members';
            $('kpiBooks').textContent = num(s.activeBooks);
            $('kpiBooksSub').textContent = 'of ' + num(s.totalBooks) + ' titles';
            const other = Math.max(s.totalCopies - s.availableCopies - s.activeLoans, 0);   // lost / withdrawn / unavailable
            VCD.doughnut('copyChart', ['Available', 'On loan', 'Lost or withdrawn'],
                [s.availableCopies, s.activeLoans, other], [COLORS.green, COLORS.blue, COLORS.gray]);
        } catch (e) { VCD.onError(e); }
    }

    async function loadBorrowing() {
        try {
            stats = await VC.get('/api/reports/borrowing-stats' + VC.query({ granularity: state.granularity, from: state.from, to: state.to }));
            drawBorrowing();
        } catch (e) { VCD.onError(e); }
    }
    function drawBorrowing() {
        VCD.bar('borrowingChart', stats.map((r) => r.period), stats.map((r) => r[series]), SERIES[series][1], false);
    }

    async function loadPopular() {
        const body = $('popularBody');
        try {
            const rows = await VC.get('/api/reports/popular-books' + VC.query({ from: state.from, to: state.to, limit: 10 }));
            if (!rows.length) {
                body.replaceChildren(el('tr', null, [el('td', { className: 'text-center text-secondary py-4', text: 'No loans in this period.', attrs: { colspan: 5 } })]));
                return;
            }
            const max = Math.max(...rows.map((r) => r.totalLoans), 1);
            body.replaceChildren(...rows.map((r) => {
                const meter = el('div', { className: 'vc-meter' }, [el('span')]);
                meter.firstChild.style.width = Math.round((r.totalLoans / max) * 100) + '%';
                return el('tr', null, [
                    el('td', { className: 'text-center fw-semibold', text: r.popularityRank }),
                    el('td', { text: r.title }),
                    el('td', { className: 'text-secondary', text: r.categoryName || '—' }),
                    el('td', null, [el('div', { className: 'vc-meter-row' }, [meter, el('span', { className: 'num', text: num(r.totalLoans) })])]),
                    el('td', { className: 'text-end', text: num(r.availableCopies) })
                ]);
            }));
        } catch (e) { VCD.onError(e); }
    }

    async function loadOverdue() {
        const ul = $('overdueList');
        try {
            const rows = await VC.get('/api/reports/overdue');
            $('overdueBar').textContent = 'Currently overdue (' + num(rows.length) + ')';
            if (!rows.length) { listEmpty(ul, 'No overdue loans.'); return; }
            rows.sort((a, b) => b.daysOverdue - a.daysOverdue);
            const shown = rows.slice(0, 8).map((r) => el('li', null, [
                el('span', { text: r.bookTitle }),
                el('span', { className: 'meta' }, [el('span', { text: r.memberName + ' · ' + r.inventoryCode }), el('span', { className: 'late', text: r.daysOverdue + ' d late' })])
            ]));
            if (rows.length > 8) shown.push(el('li', { className: 'empty', text: '+ ' + (rows.length - 8) + ' more (export CSV)' }));
            ul.replaceChildren(...shown);
        } catch (e) { VCD.onError(e); }
    }

    async function loadDueSoon() {
        const ul = $('dueSoonList');
        try {
            const { items } = await VCD.fetchPages('/api/loans', { status: 'ACTIVE' }, 5);
            const soon = items.filter((l) => !l.overdue && daysUntil(l.dueDate) <= 3).sort((a, b) => a.dueDate.localeCompare(b.dueDate));
            $('dueSoonBar').textContent = 'Active loans due soon (' + soon.length + ')';
            if (!soon.length) { listEmpty(ul, 'Nothing due in the next 3 days.'); return; }
            const rows = soon.slice(0, 8).map((l) => el('li', null, [
                el('span', { text: l.bookTitle }),
                el('span', { className: 'meta' }, [el('span', { text: l.memberName + ' · ' + l.inventoryCode }), el('span', { className: 'soon', text: daysUntil(l.dueDate) <= 0 ? 'today' : fmtDate(l.dueDate) })])
            ]));
            if (soon.length > 8) rows.push(el('li', { className: 'empty', text: '+ ' + (soon.length - 8) + ' more' }));
            ul.replaceChildren(...rows);
        } catch (e) { VCD.onError(e); }
    }

    async function loadReservations() {
        try {
            const [r, queue] = await Promise.all([
                VC.get('/api/reports/reservations' + VC.query({ from: state.from, to: state.to, limit: 5 })),
                VC.get('/api/reservations' + VC.query({ status: 'PENDING', size: 8 }))
            ]);
            $('resRate').textContent = (Math.round(r.fulfillmentRatePercent * 10) / 10) + '%';
            VCD.doughnut('resChart', ['Pending', 'Fulfilled', 'Cancelled'], [r.pendingCount, r.fulfilledCount, r.cancelledCount],
                [COLORS.orange, COLORS.green, COLORS.gray]);
            const ul = $('pendingQueue');
            const items = (queue.content || []).sort((a, b) => new Date(a.createdAt) - new Date(b.createdAt));
            if (!items.length) { listEmpty(ul, 'No pending reservations.'); return; }
            ul.replaceChildren(...items.map((x) => el('li', null, [el('span', { text: x.bookTitle }), el('span', { className: 'text-secondary', text: x.memberName })])));
        } catch (e) { VCD.onError(e); }
    }

    VCD.sections.LIBRARIAN = { load, loadRanged };
})();
