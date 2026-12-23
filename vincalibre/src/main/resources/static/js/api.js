/* Small fetch wrapper for the VinCalibre REST API (session cookie, JSON errors). */
(function () {
    'use strict';

    class ApiError extends Error {
        constructor(status, body) {
            super((body && body.message) || ('Request failed (' + status + ')'));
            this.status = status;
            this.body = body;
        }
    }

    async function request(method, url, body) {
        const opts = { method, credentials: 'same-origin', headers: { 'Accept': 'application/json' } };
        if (body !== undefined) {
            opts.headers['Content-Type'] = 'application/json';
            opts.body = JSON.stringify(body);
        }
        const res = await fetch(url, opts);
        if (res.status === 204) return null;
        let data = null;
        try { data = await res.json(); } catch (e) { /* non-JSON body */ }
        if (!res.ok) throw new ApiError(res.status, data);
        return data;
    }

    window.VC = {
        ApiError,
        get: (url) => request('GET', url),
        post: (url, body) => request('POST', url, body),
        put: (url, body) => request('PUT', url, body),
        patch: (url, body) => request('PATCH', url, body),
        del: (url) => request('DELETE', url),
        query(params) {
            const q = new URLSearchParams();
            Object.entries(params).forEach(([k, v]) => { if (v !== null && v !== undefined && v !== '') q.set(k, v); });
            const s = q.toString();
            return s ? '?' + s : '';
        }
    };
})();
