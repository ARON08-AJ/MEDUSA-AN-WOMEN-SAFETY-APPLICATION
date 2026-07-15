/* ============================================
   AUTH MODULE — Women Safety EPS
   Handles login / register / logout for web
   Contacts stored in SQLite per-user via API
   ============================================ */

const Auth = {
    token: null,
    user: null,

    async init() {
        this.token = localStorage.getItem('eps_auth_token');
        if (this.token) {
            const me = await this.fetchMe();
            if (me) {
                this.user = me;
                this._onLoggedIn();
            } else {
                // Token expired
                this.token = null;
                localStorage.removeItem('eps_auth_token');
                this._showModal('login');
            }
        } else {
            this._showModal('login');
        }
    },

    async fetchMe() {
        try {
            const res = await fetch('/api/auth/me', { headers: this._authHeaders() });
            return res.ok ? await res.json() : null;
        } catch { return null; }
    },

    _authHeaders() {
        return { 'Content-Type': 'application/json', 'Authorization': `Bearer ${this.token}` };
    },

    // ---- API calls ----
    async register(username, password) {
        const res = await fetch('/api/auth/register', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ username, password })
        });
        const data = await res.json();
        if (!res.ok) throw new Error(data.error || 'Registration failed');
        return data;
    },

    async login(username, password) {
        const res = await fetch('/api/auth/login', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ username, password })
        });
        const data = await res.json();
        if (!res.ok) throw new Error(data.error || 'Login failed');
        return data;
    },

    async logout() {
        try {
            await fetch('/api/auth/logout', { method: 'POST', headers: this._authHeaders() });
        } catch {}
        this.token = null;
        this.user = null;
        localStorage.removeItem('eps_auth_token');
        this._onLoggedOut();
    },

    // ---- UI handlers ----
    _showModal(tab) {
        const modal = document.getElementById('authModal');
        if (!modal) return;
        modal.classList.remove('hidden');
        this._switchTab(tab);
    },

    _hideModal() {
        document.getElementById('authModal')?.classList.add('hidden');
    },

    _switchTab(tab) {
        document.getElementById('authLoginForm').style.display = tab === 'login' ? '' : 'none';
        document.getElementById('authRegisterForm').style.display = tab === 'register' ? '' : 'none';
        document.getElementById('tabLogin').classList.toggle('auth-tab-active', tab === 'login');
        document.getElementById('tabRegister').classList.toggle('auth-tab-active', tab === 'register');
        document.getElementById('authError').textContent = '';
    },

    _onLoggedIn() {
        this._hideModal();
        const badge = document.getElementById('userBadge');
        const nameEl = document.getElementById('userBadgeName');
        if (badge) badge.classList.remove('hidden');
        if (nameEl) nameEl.textContent = this.user.username;
        // Tell SOS module to reload contacts from DB
        if (typeof SOS !== 'undefined') SOS.loadContacts();
    },

    _onLoggedOut() {
        const badge = document.getElementById('userBadge');
        if (badge) badge.classList.add('hidden');
        // Clear contacts display
        if (typeof SOS !== 'undefined') {
            SOS.contacts = [];
            SOS.renderContacts();
        }
        this._showModal('login');
    },

    // ---- Form submit handlers (called from HTML) ----
    async handleLogin() {
        const username = document.getElementById('loginUsername').value.trim();
        const password = document.getElementById('loginPassword').value.trim();
        const errEl = document.getElementById('authError');
        const btn = document.getElementById('btnLoginSubmit');
        if (!username || !password) { errEl.textContent = 'Please enter username and password.'; return; }
        btn.disabled = true; btn.textContent = 'Signing in...';
        try {
            const data = await this.login(username, password);
            this.token = data.token;
            this.user = { username: data.username };
            localStorage.setItem('eps_auth_token', data.token);
            this._onLoggedIn();
        } catch (e) {
            errEl.textContent = e.message;
        } finally {
            btn.disabled = false; btn.textContent = 'Sign In';
        }
    },

    async handleRegister() {
        const username = document.getElementById('regUsername').value.trim();
        const password = document.getElementById('regPassword').value.trim();
        const confirm = document.getElementById('regConfirm').value.trim();
        const errEl = document.getElementById('authError');
        const btn = document.getElementById('btnRegisterSubmit');
        if (!username || !password) { errEl.textContent = 'Please fill all fields.'; return; }
        if (password !== confirm) { errEl.textContent = 'Passwords do not match.'; return; }
        btn.disabled = true; btn.textContent = 'Creating account...';
        try {
            const data = await this.register(username, password);
            this.token = data.token;
            this.user = { username: data.username };
            localStorage.setItem('eps_auth_token', data.token);
            this._onLoggedIn();
        } catch (e) {
            errEl.textContent = e.message;
        } finally {
            btn.disabled = false; btn.textContent = 'Create Account';
        }
    }
};

function bootAuthRuntime() {
    if (window.__EPS_AUTH_BOOTED__) return;
    window.__EPS_AUTH_BOOTED__ = true;
    // Wire up tab switches
    document.getElementById('tabLogin')?.addEventListener('click', () => Auth._switchTab('login'));
    document.getElementById('tabRegister')?.addEventListener('click', () => Auth._switchTab('register'));
    // Submit buttons
    document.getElementById('btnLoginSubmit')?.addEventListener('click', () => Auth.handleLogin());
    document.getElementById('btnRegisterSubmit')?.addEventListener('click', () => Auth.handleRegister());
    // Logout
    document.getElementById('btnLogout')?.addEventListener('click', () => Auth.logout());
    // Enter key on inputs
    ['loginPassword', 'regConfirm'].forEach(id => {
        document.getElementById(id)?.addEventListener('keydown', e => {
            if (e.key === 'Enter') {
                id.startsWith('login') ? Auth.handleLogin() : Auth.handleRegister();
            }
        });
    });
    // Init auth (shows modal if not logged in)
    Auth.init();
}

window.Auth = Auth;
window.EPSBootAuth = bootAuthRuntime;

if (!window.__EPS_REACT_SHELL__) {
    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', bootAuthRuntime);
    } else {
        bootAuthRuntime();
    }
}
