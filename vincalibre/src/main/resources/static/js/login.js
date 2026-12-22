(function () {
    'use strict';
    const form = document.getElementById('loginForm');
    const errorBox = document.getElementById('loginError');
    const btn = document.getElementById('loginBtn');

    // Already signed in? Go straight to the dashboard.
    VC.get('/api/auth/me').then(() => { window.location.replace('/dashboard'); }).catch(() => {});

    form.addEventListener('submit', async (e) => {
        e.preventDefault();
        errorBox.classList.add('d-none');
        const email = document.getElementById('email').value.trim();
        const password = document.getElementById('password').value;
        if (!email || !password) {
            errorBox.textContent = 'Enter your email and password.';
            errorBox.classList.remove('d-none');
            return;
        }
        btn.disabled = true;
        try {
            await VC.post('/api/auth/login', { email, password });
            window.location.replace('/dashboard');
        } catch (err) {
            errorBox.textContent = err.status === 401 ? 'Incorrect email or password.' : err.message;
            errorBox.classList.remove('d-none');
        } finally {
            btn.disabled = false;
        }
    });
})();
