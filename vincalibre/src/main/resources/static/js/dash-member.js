/* MEMBER section: the signed-in member's own loans and reservations.
   APIs: GET /api/loans/my, GET /api/reservations/my (both restricted to the MEMBER role). */
(function () {
    'use strict';
    const { $, el, num, fmtDate, daysUntil, listEmpty, COLORS, LOAN_LIMIT } = VCD;
    const SOON_DAYS = 3;

    async function load() {
        try {
            const [loans, res] = await Promise.all([
                VCD.fetchPages('/api/loans/my', {}, 5),
                VC.get('/api/reservations/my' + VC.query({ status: 'PENDING', size: 20 }))
            ]);
            render(loans.items, loans.total, res.content || []);
        } catch (e) { VCD.onError(e); }
    }

    function render(all, total, reservations) {
        const active = all.filter((l) => !l.returnDate);
        const overdue = active.filter((l) => l.overdue);
        const soon = active.filter((l) => !l.overdue && daysUntil(l.dueDate) <= SOON_DAYS);
        const onTime = active.length - overdue.length - soon.length;

        $('mKpiActive').textContent = active.length + ' / ' + LOAN_LIMIT;
        $('mKpiActiveSub').textContent = Math.max(LOAN_LIMIT - active.length, 0) + ' more allowed';
        $('mKpiSoon').textContent = num(soon.length);
        $('mKpiOverdue').textContent = num(overdue.length);
        const od = $('mKpiOverdueSub');
        od.textContent = overdue.length ? 'return to borrow again' : 'none, well done';
        od.classList.toggle('down', overdue.length > 0);
        $('mKpiRes').textContent = num(reservations.length);
        $('mKpiTotal').textContent = num(total);
        $('mKpiTotalSub').textContent = all.length < total ? 'latest ' + all.length + ' charted' : 'since you joined';

        monthlyChart(all);
        VCD.doughnut('mStatusChart', ['On time', 'Due soon', 'Overdue'], [onTime, soon.length, overdue.length],
            [COLORS.blue, COLORS.orange, COLORS.red]);
        activeLoans(active);
        reservationList(reservations);
        history(all);
    }

    function monthlyChart(all) {
        const labels = [], keys = [];
        const now = new Date();
        for (let i = 11; i >= 0; i--) {
            const d = new Date(now.getFullYear(), now.getMonth() - i, 1);
            const k = d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0');
            keys.push(k);
            labels.push(d.toLocaleDateString('en-GB', { month: 'short', year: '2-digit' }));
        }
        const counts = Object.fromEntries(keys.map((k) => [k, 0]));
        all.forEach((l) => { const k = String(l.checkoutDate).slice(0, 7); if (k in counts) counts[k]++; });
        const values = keys.map((k) => counts[k]);
        VCD.bar('mMonthlyChart', labels, values, COLORS.blue, false);
        VCD.setEmpty('mMonthlyChart', values.every((v) => !v));
    }

    function activeLoans(active) {
        const ul = $('mLoansList');
        $('mLoansBar').textContent = 'Sorted by due date (' + active.length + ')';
        if (!active.length) { listEmpty(ul, 'You have no active loans.'); return; }
        active.sort((a, b) => a.dueDate.localeCompare(b.dueDate));
        ul.replaceChildren(...active.map((l) => {
            const d = daysUntil(l.dueDate);
            let status, cls = '';
            if (l.overdue) { status = l.daysOverdue + ' d late'; cls = 'late'; }
            else if (d <= SOON_DAYS) { status = d <= 0 ? 'due today' : 'due in ' + d + ' d'; cls = 'soon'; }
            else status = 'in ' + d + ' days';
            const title = el('span', { text: l.bookTitle });
            if (l.renewalCount > 0) title.appendChild(el('span', { className: 'badge-soft', text: 'renewed' }));
            return el('li', null, [title, el('span', { className: 'meta' }, [
                el('span', { text: 'Due ' + fmtDate(l.dueDate) + ' · ' + l.inventoryCode }),
                el('span', { className: cls, text: status })
            ])]);
        }));
    }

    function reservationList(rows) {
        const ul = $('mResList');
        if (!rows.length) { listEmpty(ul, 'No pending reservations.'); return; }
        ul.replaceChildren(...rows.map((r) => el('li', null, [
            el('span', { text: r.bookTitle }),
            el('strong', { text: r.queuePosition ? '#' + r.queuePosition : '' })
        ])));
    }

    function history(all) {
        const ul = $('mHistoryList');
        const returned = all.filter((l) => l.returnDate).sort((a, b) => b.returnDate.localeCompare(a.returnDate)).slice(0, 5);
        if (!returned.length) { listEmpty(ul, 'No returned books yet.'); return; }
        ul.replaceChildren(...returned.map((l) => el('li', null, [
            el('span', { text: l.bookTitle }),
            el('span', { className: 'meta' }, [el('span', { text: 'Returned ' + fmtDate(l.returnDate) })])
        ])));
    }

    VCD.sections.MEMBER = { load, loadRanged: null };
})();
