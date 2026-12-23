/* Helpers shared by the management pages (window.VCA): session gate, toasts, confirm dialog,
   pagination, form validation messages. All text is inserted with textContent, never innerHTML. */
(function () {
    'use strict';

    const VCA = window.VCA = { me: null };
    const nf = new Intl.NumberFormat('en-US');

    /* ---------- DOM + formatting ---------- */
    VCA.$ = (id) => document.getElementById(id);
    VCA.el = function (tag, opts, children) {
        const n = document.createElement(tag);
        if (opts) {
            if (opts.className) n.className = opts.className;
            if (opts.text !== undefined && opts.text !== null) n.textContent = opts.text;
            if (opts.attrs) Object.entries(opts.attrs).forEach(([k, v]) => n.setAttribute(k, v));
        }
        (children || []).forEach((c) => c && n.appendChild(c));
        return n;
    };
    VCA.num = (v) => nf.format(v ?? 0);
    VCA.isStaff = () => !!VCA.me && (VCA.me.role === 'ADMIN' || VCA.me.role === 'LIBRARIAN');
    VCA.isAdmin = () => !!VCA.me && VCA.me.role === 'ADMIN';
    VCA.fmtDate = (s) => (s ? new Date(String(s).slice(0, 10) + 'T00:00:00').toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric' }) : '—');
    VCA.fmtDateTime = (s) => (s ? new Date(s).toLocaleString('en-GB', { day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' }) : '—');
    VCA.label = (code) => {
        if (!code) return '—';
        const t = String(code).replace(/_/g, ' ').toLowerCase();
        return t.charAt(0).toUpperCase() + t.slice(1);
    };
    VCA.debounce = (fn, ms) => { let t; return (...a) => { clearTimeout(t); t = setTimeout(() => fn(...a), ms); }; };
    VCA.badge = (text, kind) => VCA.el('span', { className: 'vc-badge vc-badge-' + (kind || 'gray'), text });
    VCA.statusKind = (s) => ({
        ACTIVE: 'green', AVAILABLE: 'green', IN_SERVICE: 'green', FULFILLED: 'green', RETURNED: 'gray',
        PENDING: 'orange', SUSPENDED: 'orange', ON_LOAN: 'blue', OVERDUE: 'red',
        LOST: 'red', WITHDRAWN: 'gray', INACTIVE: 'gray', CANCELLED: 'gray'
    }[s] || 'gray');
    VCA.params = () => new URLSearchParams(window.location.search);

    /* ---------- session gate ---------- */
    VCA.init = async function (allowedRoles) {
        let me;
        try {
            me = await VC.get('/api/auth/me');
        } catch (e) {
            if (e.status === 401) { window.location.replace('/login'); return null; }
            VCA.toast('Could not reach the server: ' + e.message, 'danger');
            return null;
        }
        VCA.me = me;
        VCA.$('vcUserName').textContent = me.fullName;
        const badge = VCA.$('vcUserRole');
        badge.textContent = me.role;
        badge.classList.remove('d-none');
        VCA.$('vcLogout').addEventListener('click', async () => {
            try { await VC.post('/api/auth/logout'); } catch (e) { /* ignore */ }
            window.location.replace('/login');
        });
        if (allowedRoles && !allowedRoles.includes(me.role)) {
            window.location.replace('/dashboard');
            return null;
        }
        return me;
    };

    /* ---------- errors ---------- */
    VCA.handle = function (err) {
        if (err && err.status === 401) { window.location.replace('/login'); return; }
        if (err && err.status === 403) { VCA.toast('You do not have permission to do that.', 'danger'); return; }
        VCA.toast((err && err.message) || 'Something went wrong.', 'danger');
    };

    /* ---------- toasts ---------- */
    VCA.toast = function (message, kind) {
        let box = document.querySelector('.toast-container');
        if (!box) {
            box = VCA.el('div', { className: 'toast-container position-fixed top-0 end-0 p-3' });
            document.body.appendChild(box);
        }
        const k = kind || 'success';
        const t = VCA.el('div', { className: 'toast align-items-center text-bg-' + k + ' border-0', attrs: { role: k === 'danger' ? 'alert' : 'status' } }, [
            VCA.el('div', { className: 'd-flex' }, [
                VCA.el('div', { className: 'toast-body', text: message }),
                VCA.el('button', { className: 'btn-close btn-close-white me-2 m-auto', attrs: { type: 'button', 'data-bs-dismiss': 'toast', 'aria-label': 'Close' } })
            ])
        ]);
        box.appendChild(t);
        const inst = new bootstrap.Toast(t, { delay: k === 'danger' ? 7000 : 3500 });
        t.addEventListener('hidden.bs.toast', () => t.remove());
        inst.show();
    };

    /* ---------- confirm dialog ---------- */
    VCA.confirm = function ({ title, message, okLabel, danger }) {
        return new Promise((resolve) => {
            const ok = VCA.el('button', { className: 'btn ' + (danger ? 'btn-danger' : 'btn-dark'), text: okLabel || 'Confirm', attrs: { type: 'button' } });
            const cancel = VCA.el('button', { className: 'btn btn-outline-dark', text: 'Cancel', attrs: { type: 'button', 'data-bs-dismiss': 'modal' } });
            const modal = VCA.el('div', { className: 'modal fade', attrs: { tabindex: '-1', 'aria-hidden': 'true' } }, [
                VCA.el('div', { className: 'modal-dialog modal-dialog-centered' }, [
                    VCA.el('div', { className: 'modal-content' }, [
                        VCA.el('div', { className: 'modal-header' }, [VCA.el('h2', { className: 'modal-title fs-5', text: title || 'Please confirm' })]),
                        VCA.el('div', { className: 'modal-body', text: message }),
                        VCA.el('div', { className: 'modal-footer' }, [cancel, ok])
                    ])
                ])
            ]);
            document.body.appendChild(modal);
            const inst = new bootstrap.Modal(modal);
            let result = false;
            ok.addEventListener('click', () => { result = true; inst.hide(); });
            modal.addEventListener('hidden.bs.modal', () => { modal.remove(); resolve(result); });
            inst.show();
        });
    };

    /* ---------- form helpers ---------- */
    VCA.clearErrors = function (form) {
        form.querySelectorAll('.is-invalid').forEach((n) => n.classList.remove('is-invalid'));
        form.querySelectorAll('.invalid-feedback.vc-dyn').forEach((n) => n.remove());
        const a = form.querySelector('.form-alert');
        if (a) { a.classList.add('d-none'); a.textContent = ''; }
    };
    VCA.showErrors = function (form, err) {
        VCA.clearErrors(form);
        const fields = err && err.body && err.body.fieldErrors;
        let placed = false;
        if (fields) {
            Object.entries(fields).forEach(([name, msg]) => {
                const input = form.elements[name];
                const target = input && (input.length !== undefined && !input.tagName ? input[0] : input);
                if (!target) return;
                target.classList.add('is-invalid');
                target.insertAdjacentElement('afterend', VCA.el('div', { className: 'invalid-feedback vc-dyn', text: msg }));
                placed = true;
            });
        }
        const a = form.querySelector('.form-alert');
        if (a && (!placed || !fields)) {
            a.textContent = (err && err.message) || 'The request failed.';
            a.classList.remove('d-none');
        } else if (a && placed) {
            a.textContent = 'Please correct the highlighted fields.';
            a.classList.remove('d-none');
        }
    };
    /* Disable a button while a promise runs. */
    VCA.busy = async function (btn, promise) {
        btn.disabled = true;
        try { return await promise; } finally { btn.disabled = false; }
    };
    VCA.modal = (id) => bootstrap.Modal.getOrCreateInstance(VCA.$(id));

    /* ---------- table helpers ---------- */
    VCA.tableMessage = function (tbody, cols, text) {
        tbody.replaceChildren(VCA.el('tr', null, [VCA.el('td', { className: 'vc-table-empty', text, attrs: { colspan: cols } })]));
    };
    VCA.td = (content, className) => {
        const td = VCA.el('td', { className: className || '' });
        if (content instanceof Node) td.appendChild(content); else td.textContent = content ?? '';
        return td;
    };
    VCA.btn = (text, className, onClick, icon) => {
        const b = VCA.el('button', { className: 'btn ' + className, attrs: { type: 'button' } });
        if (icon) b.appendChild(VCA.el('i', { className: 'bi bi-' + icon }));
        b.appendChild(document.createTextNode((icon ? ' ' : '') + text));
        b.addEventListener('click', onClick);
        return b;
    };

    /* ---------- pagination ---------- */
    VCA.pager = function (container, res, goTo) {
        container.replaceChildren();
        if (!res || !res.totalElements) return;
        const from = res.page * res.size + 1;
        const to = Math.min((res.page + 1) * res.size, res.totalElements);
        container.appendChild(VCA.el('span', { text: 'Showing ' + from + '–' + to + ' of ' + VCA.num(res.totalElements) }));
        if (res.totalPages <= 1) return;
        const ul = VCA.el('ul', { className: 'pagination pagination-sm' });
        const item = (label, page, disabled, active) => {
            const a = VCA.el('button', { className: 'page-link', text: label, attrs: { type: 'button' } });
            if (!disabled && !active) a.addEventListener('click', () => goTo(page));
            ul.appendChild(VCA.el('li', { className: 'page-item' + (disabled ? ' disabled' : '') + (active ? ' active' : '') }, [a]));
        };
        item('Previous', res.page - 1, res.page === 0);
        const start = Math.max(0, Math.min(res.page - 2, res.totalPages - 5));
        for (let p = start; p < Math.min(res.totalPages, start + 5); p++) item(String(p + 1), p, false, p === res.page);
        item('Next', res.page + 1, res.page >= res.totalPages - 1);
        container.appendChild(VCA.el('nav', { attrs: { 'aria-label': 'Pages' } }, [ul]));
    };

    /* ---------- typeahead picker (search by text, or type an exact ID) ---------- */
    /* opts: { input, list, chosen, search(text) -> Promise<items>, byId(id) -> Promise<item|null>,
               render(item) -> {title, sub}, onPick(item|null), emptyText (optional) } */
    VCA.picker = function (opts) {
        let current = null;
        const closeList = () => { opts.list.replaceChildren(); opts.list.classList.add('d-none'); };
        const pick = (item) => {
            current = item;
            closeList();
            opts.input.value = '';
            opts.chosen.replaceChildren();
            if (item) {
                const r = opts.render(item);
                opts.chosen.appendChild(VCA.el('span', { className: 'fw-semibold', text: r.title + (r.sub ? ' · ' + r.sub : '') }));
                opts.chosen.appendChild(VCA.btn('Clear', 'btn-sm btn-outline-dark', () => pick(null)));
                opts.chosen.classList.remove('d-none');
            } else {
                opts.chosen.classList.add('d-none');
            }
            opts.onPick(item);
        };
        const run = VCA.debounce(async () => {
            const text = opts.input.value.trim();
            if (!text) { closeList(); return; }
            try {
                let items = await opts.search(text);
                if (/^\d+$/.test(text) && opts.byId) {            // an exact ID can be typed straight in
                    const byId = await opts.byId(Number(text)).catch(() => null);
                    if (byId && !items.some((i) => JSON.stringify(i) === JSON.stringify(byId))) items = [byId, ...items];
                }
                opts.list.replaceChildren();
                if (!items.length) {
                    opts.list.appendChild(VCA.el('div', { className: 'p-2 text-secondary small', text: opts.emptyText || 'No matches' }));
                } else {
                    items.slice(0, 8).forEach((it) => {
                        const r = opts.render(it);
                        const b = VCA.el('button', { attrs: { type: 'button' } }, [document.createTextNode(r.title), VCA.el('small', { text: r.sub || '' })]);
                        b.addEventListener('click', () => pick(it));
                        opts.list.appendChild(b);
                    });
                }
                opts.list.classList.remove('d-none');
            } catch (e) { VCA.handle(e); }
        }, 250);
        opts.input.addEventListener('input', run);
        opts.input.addEventListener('keydown', (e) => { if (e.key === 'Escape') closeList(); });
        document.addEventListener('click', (e) => { if (!opts.input.parentElement.contains(e.target)) closeList(); });
        opts.chosen.classList.add('d-none');
        closeList();
        return { get: () => current, clear: () => pick(null), set: pick };
    };
})();
