/* Shared helpers for the role sections of the dashboard (window.VCD). */
(function () {
    'use strict';

    const VCD = window.VCD = { sections: {}, charts: {}, state: { granularity: 'MONTHLY', from: '', to: '' } };
    const nf = new Intl.NumberFormat('en-US');

    VCD.$ = (id) => document.getElementById(id);
    VCD.COLORS = { blue: '#1a73b8', teal: '#1aa39a', orange: '#f5883a', purple: '#8e5fa8', gray: '#b4bac0', red: '#c4283a', green: '#2e9b4f', black: '#1d1d1b' };
    VCD.LOAN_LIMIT = 5;   // initial circulation rule: up to five active loans

    /* ---------- DOM + formatting ---------- */
    VCD.el = function (tag, opts, children) {
        const n = document.createElement(tag);
        if (opts) {
            if (opts.className) n.className = opts.className;
            if (opts.text !== undefined) n.textContent = opts.text;
            if (opts.attrs) Object.entries(opts.attrs).forEach(([k, v]) => n.setAttribute(k, v));
        }
        (children || []).forEach((c) => n.appendChild(c));
        return n;
    };
    VCD.num = (v) => nf.format(v ?? 0);
    VCD.pct = (a, b) => (b > 0 ? Math.round((a / b) * 1000) / 10 + '%' : '0%');
    VCD.iso = function (d) {
        const p = (n) => String(n).padStart(2, '0');
        return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate());
    };
    VCD.defaultRange = function (g) {
        const to = new Date(), from = new Date();
        if (g === 'DAILY') from.setDate(from.getDate() - 29);
        else if (g === 'MONTHLY') { from.setMonth(from.getMonth() - 11); from.setDate(1); }
        else { from.setFullYear(from.getFullYear() - 4); from.setMonth(0); from.setDate(1); }
        return { from: VCD.iso(from), to: VCD.iso(to) };
    };
    // 'yyyy-mm-dd' (LocalDate) or ISO date-time -> local Date at midnight
    VCD.parseDay = (s) => new Date(String(s).slice(0, 10) + 'T00:00:00');
    VCD.fmtDate = (s) => VCD.parseDay(s).toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric' });
    VCD.fmtDateTime = (s) => new Date(s).toLocaleString('en-GB', { day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit' });
    VCD.daysUntil = function (dueDate) {
        const t = new Date(); t.setHours(0, 0, 0, 0);
        return Math.round((VCD.parseDay(dueDate) - t) / 86400000);
    };
    VCD.listEmpty = (ul, text) => ul.replaceChildren(VCD.el('li', { className: 'empty', text }));

    /* ---------- alerts + errors ---------- */
    VCD.alert = function (kind, msg) {
        const a = VCD.$('pageAlert');
        a.className = 'alert alert-' + kind;
        a.textContent = msg;
    };
    VCD.clearAlert = () => { VCD.$('pageAlert').className = 'alert d-none'; };
    VCD.onError = function (err) {
        if (err.status === 401) { window.location.replace('/login'); return; }
        if (err.status === 403) { VCD.alert('danger', 'You do not have permission to view this data.'); return; }
        VCD.alert('danger', err.message || 'Something went wrong while loading the dashboard.');
    };

    /* ---------- paging (the API caps page size at 100) ---------- */
    VCD.fetchPages = async function (url, params, maxPages) {
        const out = []; let total = 0;
        for (let page = 0; page < maxPages; page++) {
            const res = await VC.get(url + VC.query(Object.assign({}, params, { page, size: 100 })));
            out.push(...(res.content || []));
            total = res.totalElements;
            if (page + 1 >= res.totalPages) break;
        }
        return { items: out, total };
    };

    /* ---------- Chart.js ---------- */
    if (window.Chart) {
        Chart.defaults.font.family = getComputedStyle(document.body).fontFamily;
        Chart.defaults.color = '#4b5258';
    }
    VCD.setEmpty = (id, empty) => VCD.$(id + 'Empty').classList.toggle('d-none', !empty);

    VCD.chart = function (id, config) {
        if (VCD.charts[id]) VCD.charts[id].destroy();
        VCD.charts[id] = new Chart(VCD.$(id), config);
        return VCD.charts[id];
    };
    VCD.doughnut = function (id, labels, values, colors) {
        const empty = values.every((v) => !v);
        VCD.setEmpty(id, empty);
        VCD.chart(id, {
            type: 'doughnut',
            data: { labels, datasets: [{ data: values, backgroundColor: colors, borderWidth: 2, borderColor: '#fff' }] },
            options: { responsive: true, maintainAspectRatio: false, cutout: '62%',
                plugins: { legend: { position: 'bottom', labels: { boxWidth: 12, usePointStyle: true } } } }
        });
    };
    VCD.bar = function (id, labels, values, color, horizontal) {
        VCD.setEmpty(id, !values.length);
        VCD.chart(id, {
            type: 'bar',
            data: { labels, datasets: [{ data: values, backgroundColor: color, maxBarThickness: 46 }] },
            options: { responsive: true, maintainAspectRatio: false, indexAxis: horizontal ? 'y' : 'x',
                plugins: { legend: { display: false } },
                scales: { [horizontal ? 'x' : 'y']: { beginAtZero: true, ticks: { precision: 0 }, grid: { color: '#e6e8ea' } },
                          [horizontal ? 'y' : 'x']: { grid: { display: false } } } }
        });
    };
    VCD.line = function (id, labels, values, color) {
        VCD.setEmpty(id, !values.length);
        VCD.chart(id, {
            type: 'line',
            data: { labels, datasets: [{ data: values, borderColor: color, backgroundColor: color + '22', fill: true, tension: .25, pointRadius: 3 }] },
            options: { responsive: true, maintainAspectRatio: false, plugins: { legend: { display: false } },
                scales: { y: { beginAtZero: true, ticks: { precision: 0 }, grid: { color: '#e6e8ea' } }, x: { grid: { display: false } } } }
        });
    };
})();
