"""
Women Safety EPS - Web Server
Serves the website and proxies all external APIs to avoid CORS + keep keys secure.

Endpoints:
  /ors/*         → OpenRouteService (routing, geocoding)
  /api/search    → DuckDuckGo web search
  /api/analyze   → DeepSeek-V3.2 AI analysis (via NVIDIA)

Run: python server.py
"""
from http.server import HTTPServer, SimpleHTTPRequestHandler
import json
import urllib.request
import urllib.error
import urllib.parse
import os
import sys
import ssl
import re
import sqlite3
import hashlib
import secrets
from datetime import datetime, timedelta
from pathlib import Path

if hasattr(sys.stdout, 'reconfigure'):
    sys.stdout.reconfigure(encoding='utf-8')
if hasattr(sys.stderr, 'reconfigure'):
    sys.stderr.reconfigure(encoding='utf-8')

# ============ CONFIG ============
ROOT_DIR = Path(__file__).resolve().parent
DIST_DIR = ROOT_DIR / 'dist'
PUBLIC_DIR = ROOT_DIR / 'public'
STATIC_DIR = DIST_DIR if DIST_DIR.exists() else PUBLIC_DIR

ORS_API_KEY = '5b3ce3597851110001cf6248e9b839e4ae884eac934e07c8779d7b5c'
ORS_BASE = 'https://api.openrouteservice.org'
NVIDIA_API_KEY = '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'
NVIDIA_BASE_URL = 'https://integrate.api.nvidia.com/v1'
DEEPSEEK_MODEL = 'meta/llama-3.3-70b-instruct'
DDG_URL = 'https://html.duckduckgo.com/html/'
PORT = int(os.environ.get('PORT', '3000'))

# Maileroo email API (requires verified domain — use Gmail SMTP below instead)
# MAILEROO_API_KEY = 'b012fd55d5638a901b63245f9e8c0e1af7ad5b52bc8f24cace62bcfe01b3b150'
# MAILEROO_API_URL = 'https://smtp.maileroo.com/api/v2/emails'

# Mailjet Email API (Works seamlessly on Render HTTP API rules)
MAILJET_API_KEY    = 'd81fb78ab277e891aedaa808ca38e889'
MAILJET_SECRET_KEY = '975a19e470e986f9ad8c379de97ce37f'
GMAIL_USER         = 'krishkanthkrce@gmail.com'    # This must be verified in Mailjet as a sender
SOS_FROM_NAME    = 'Women Safety EPS — Emergency Alert'

# SSL context that doesn't verify (for proxying)
ssl_ctx = ssl.create_default_context()
ssl_ctx.check_hostname = False
ssl_ctx.verify_mode = ssl.CERT_NONE

# ============ SQLITE DB ============
DB_PATH = str(ROOT_DIR / 'safety_users.db')

def db_conn():
    conn = sqlite3.connect(DB_PATH)
    conn.row_factory = sqlite3.Row
    return conn

def init_db():
    with db_conn() as conn:
        conn.executescript('''
            CREATE TABLE IF NOT EXISTS users (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                username TEXT UNIQUE NOT NULL,
                password_hash TEXT NOT NULL,
                created_at DATETIME DEFAULT CURRENT_TIMESTAMP
            );
            CREATE TABLE IF NOT EXISTS contacts (
                id TEXT PRIMARY KEY,
                user_id INTEGER NOT NULL,
                name TEXT NOT NULL,
                phone TEXT DEFAULT \'\',
                email TEXT DEFAULT \'\',
                FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
            );
            CREATE TABLE IF NOT EXISTS sessions (
                token TEXT PRIMARY KEY,
                user_id INTEGER NOT NULL,
                expires_at DATETIME NOT NULL
            );
        ''')

init_db()

def hash_password(password):
    salt = secrets.token_hex(16)
    key = hashlib.pbkdf2_hmac('sha256', password.encode(), salt.encode(), 200000)
    return f"{salt}:{key.hex()}"

def verify_password(password, stored):
    try:
        salt, key_hex = stored.split(':')
        key = hashlib.pbkdf2_hmac('sha256', password.encode(), salt.encode(), 200000)
        return key.hex() == key_hex
    except Exception:
        return False

def create_session(user_id):
    token = secrets.token_urlsafe(32)
    expires = (datetime.utcnow() + timedelta(days=30)).strftime('%Y-%m-%d %H:%M:%S')
    with db_conn() as conn:
        conn.execute('INSERT INTO sessions (token, user_id, expires_at) VALUES (?, ?, ?)',
                     (token, user_id, expires))
    return token

def get_user_from_token(token):
    if not token:
        return None
    with db_conn() as conn:
        row = conn.execute(
            'SELECT u.id, u.username FROM sessions s JOIN users u ON u.id = s.user_id '
            'WHERE s.token = ? AND s.expires_at > ?',
            (token, datetime.utcnow().strftime('%Y-%m-%d %H:%M:%S'))
        ).fetchone()
    return dict(row) if row else None


class SafetyHandler(SimpleHTTPRequestHandler):
    """Full proxy server for Women Safety EPS website."""

    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=str(STATIC_DIR), **kwargs)

    # ---- CORS ----
    def _cors_headers(self):
        self.send_header('Access-Control-Allow-Origin', '*')
        self.send_header('Access-Control-Allow-Methods', 'GET, POST, DELETE, OPTIONS')
        self.send_header('Access-Control-Allow-Headers', 'Content-Type, Authorization')

    def do_OPTIONS(self):
        self.send_response(200)
        self._cors_headers()
        self.end_headers()

    # ---- ROUTING ----
    def do_GET(self):
        parsed_path = urllib.parse.urlparse(self.path).path
        print(f"  📡 GET path: {self.path}")
        if parsed_path.startswith('/ors/'):
            self._proxy_ors_get()
        elif parsed_path.startswith('/api/search'):
            self._handle_search()
        elif parsed_path.startswith('/api/places'):
            self._handle_places()
        elif parsed_path.startswith('/api/geocode'):
            self._handle_geocode()
        elif parsed_path.startswith('/api/reverse-geocode'):
            self._handle_reverse_geocode()
        elif parsed_path == '/api/auth/me':
            self._handle_auth_me()
        elif parsed_path == '/api/contacts':
            self._handle_contacts_get()
        else:
            self._serve_static_or_spa()

    def _serve_static_or_spa(self):
        parsed_path = urllib.parse.unquote(urllib.parse.urlparse(self.path).path)
        static_root = STATIC_DIR.resolve()

        if parsed_path != '/':
            requested = (static_root / parsed_path.lstrip('/')).resolve()
            try:
                requested.relative_to(static_root)
            except ValueError:
                self.send_error(403, 'Forbidden')
                return
            if requested.exists() and requested.is_file():
                super().do_GET()
                return

        index_path = static_root / 'index.html'
        if index_path.exists():
            self.path = '/index.html'
            super().do_GET()
            return

        self._json_response(503, {
            'error': 'React build not found',
            'message': 'Run npm install and npm run build inside the react app folder first.'
        })

    def do_POST(self):
        print(f"  📡 POST path: {self.path}")
        if self.path.startswith('/ors/'):
            self._proxy_ors_post()
        elif self.path.startswith('/api/analyze'):
            self._handle_analyze()
        elif self.path.startswith('/api/places-bulk'):
            content_len = int(self.headers.get('Content-Length', 0))
            body = self.rfile.read(content_len)
            data = json.loads(body.decode('utf-8'))
            self._handle_places_bulk(data.get('coords', []))
        elif self.path == '/api/auth/register':
            self._handle_auth_register()
        elif self.path == '/api/auth/login':
            self._handle_auth_login()
        elif self.path == '/api/auth/logout':
            self._handle_auth_logout()
        elif self.path == '/api/contacts':
            self._handle_contacts_post()
        elif self.path == '/api/sos/email':
            self._handle_sos_email()
        else:
            self.send_error(404, 'Unknown POST endpoint')

    def do_DELETE(self):
        print(f"  📡 DELETE path: {self.path}")
        if self.path.startswith('/api/contacts/'):
            self._handle_contacts_delete()
        else:
            self.send_error(404, 'Unknown DELETE endpoint')

    # ============================
    # AUTH HELPERS
    # ============================
    def _get_token(self):
        auth = self.headers.get('Authorization', '')
        return auth.replace('Bearer ', '').strip() or None

    def _read_json_body(self):
        length = int(self.headers.get('Content-Length', 0))
        if length == 0:
            return {}
        return json.loads(self.rfile.read(length).decode('utf-8'))

    def _finish_response(self, body):
        try:
            self.end_headers()
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionAbortedError, ConnectionResetError) as e:
            print(f'  Client disconnected before response completed: {e}')

    def _json_response(self, code, data):
        body = json.dumps(data).encode('utf-8')
        self.send_response(code)
        self.send_header('Content-Type', 'application/json')
        self.send_header('Content-Length', len(body))
        self._cors_headers()
        self._finish_response(body)

    # ============================
    # AUTH ENDPOINTS
    # ============================
    def _handle_auth_register(self):
        data = self._read_json_body()
        username = (data.get('username') or '').strip().lower()
        password = (data.get('password') or '').strip()
        if len(username) < 3:
            return self._json_response(400, {'error': 'Username must be at least 3 characters'})
        if len(password) < 6:
            return self._json_response(400, {'error': 'Password must be at least 6 characters'})
        try:
            with db_conn() as conn:
                conn.execute('INSERT INTO users (username, password_hash) VALUES (?, ?)',
                             (username, hash_password(password)))
            with db_conn() as conn:
                user = conn.execute('SELECT id FROM users WHERE username = ?', (username,)).fetchone()
            token = create_session(user['id'])
            print(f'  ✅ Registered user: {username}')
            return self._json_response(201, {'token': token, 'username': username})
        except sqlite3.IntegrityError:
            return self._json_response(409, {'error': 'Username already taken'})

    def _handle_auth_login(self):
        data = self._read_json_body()
        username = (data.get('username') or '').strip().lower()
        password = (data.get('password') or '').strip()
        with db_conn() as conn:
            user = conn.execute('SELECT id, password_hash FROM users WHERE username = ?',
                                (username,)).fetchone()
        if not user or not verify_password(password, user['password_hash']):
            return self._json_response(401, {'error': 'Invalid username or password'})
        token = create_session(user['id'])
        print(f'  ✅ Login: {username}')
        return self._json_response(200, {'token': token, 'username': username})

    def _handle_auth_logout(self):
        token = self._get_token()
        if token:
            with db_conn() as conn:
                conn.execute('DELETE FROM sessions WHERE token = ?', (token,))
        return self._json_response(200, {'ok': True})

    def _handle_auth_me(self):
        user = get_user_from_token(self._get_token())
        if not user:
            return self._json_response(401, {'error': 'Not authenticated'})
        return self._json_response(200, {'username': user['username'], 'id': user['id']})

    # ============================
    # CONTACTS CRUD
    # ============================
    def _handle_contacts_get(self):
        user = get_user_from_token(self._get_token())
        if not user:
            return self._json_response(401, {'error': 'Not authenticated'})
        with db_conn() as conn:
            rows = conn.execute(
                'SELECT id, name, phone, email FROM contacts WHERE user_id = ? ORDER BY rowid',
                (user['id'],)).fetchall()
        return self._json_response(200, [dict(r) for r in rows])

    def _handle_contacts_post(self):
        user = get_user_from_token(self._get_token())
        if not user:
            return self._json_response(401, {'error': 'Not authenticated'})
        data = self._read_json_body()
        name = (data.get('name') or '').strip()
        phone = (data.get('phone') or '').strip()
        email = (data.get('email') or '').strip()
        if not name or (not phone and not email):
            return self._json_response(400, {'error': 'Name and at least phone or email required'})
        contact_id = secrets.token_hex(8)
        with db_conn() as conn:
            conn.execute('INSERT INTO contacts (id, user_id, name, phone, email) VALUES (?, ?, ?, ?, ?)',
                         (contact_id, user['id'], name, phone, email))
        return self._json_response(201, {'id': contact_id, 'name': name, 'phone': phone, 'email': email})

    def _handle_contacts_delete(self):
        user = get_user_from_token(self._get_token())
        if not user:
            return self._json_response(401, {'error': 'Not authenticated'})
        # /api/contacts/<id>
        contact_id = self.path.split('/')[-1]
        with db_conn() as conn:
            conn.execute('DELETE FROM contacts WHERE id = ? AND user_id = ?', (contact_id, user['id']))
        return self._json_response(200, {'ok': True})

    # ==============================
    # SOS EMAIL (Maileroo)
    # ==============================
    def _handle_sos_email(self):
        """
        POST /api/sos/email
        Sends a comprehensive SOS email to all emergency contacts via Maileroo.
        Payload:
          { lat, lng, location_name, safety_status, reason, offline_since,
            journey_start, avg_pace_min_km, suspicious_activity,
            contacts: [{name, phone, email}],
            all_contacts_summary: "..."  }
        """
        try:
            data = self._read_json_body()
        except Exception:
            return self._json_response(400, {'error': 'Invalid JSON'})

        lat       = data.get('lat')
        lng       = data.get('lng')
        loc_name  = data.get('location_name', 'Unknown location')
        safety    = data.get('safety_status', 'UNKNOWN')
        reason    = data.get('reason', 'SOS triggered')
        offline_since = data.get('offline_since')         # ISO string or None
        journey_start = data.get('journey_start')         # ISO string or None
        avg_pace  = data.get('avg_pace_min_km')           # float min/km or None
        suspicious = data.get('suspicious_activity', [])  # list of strings
        contacts  = data.get('contacts', [])              # [{name, phone, email}]
        trip_distance_km = data.get('trip_distance_km', 0)

        now_str = datetime.now().strftime('%d %b %Y, %I:%M %p')

        # Calculate offline duration
        offline_duration_str = 'Unknown'
        if offline_since:
            try:
                from datetime import timezone
                offline_dt = datetime.fromisoformat(offline_since.replace('Z', '+00:00'))
                offline_dt = offline_dt.replace(tzinfo=None)
                diff = datetime.utcnow() - offline_dt
                mins = int(diff.total_seconds() / 60)
                offline_duration_str = f'{mins} minutes ago' if mins < 120 else f'{mins//60} hrs {mins%60} min ago'
            except Exception:
                pass

        # Journey duration
        journey_duration_str = 'Unknown'
        if journey_start:
            try:
                j_dt = datetime.fromisoformat(journey_start.replace('Z', '+00:00'))
                j_dt = j_dt.replace(tzinfo=None)
                diff = datetime.utcnow() - j_dt
                jmins = int(diff.total_seconds() / 60)
                journey_duration_str = f'{jmins} min' if jmins < 120 else f'{jmins//60} hrs {jmins%60} min'
            except Exception:
                pass

        # Fetch nearby POIs
        pois = self._fetch_nearby_pois(lat, lng) if (lat and lng) else {}

        # Maps link
        maps_link = f'https://www.google.com/maps?q={lat},{lng}' if (lat and lng) else '#'

        # Build contacts-all summary
        all_contacts_rows = ''.join(
            f'<tr><td style="padding:6px 12px">{c.get("name","")}</td>'
            f'<td style="padding:6px 12px">{c.get("phone","—")}</td>'
            f'<td style="padding:6px 12px">{c.get("email","—")}</td></tr>'
            for c in contacts
        )

        # Build suspicious activity list
        sus_html = ''
        if suspicious:
            items = ''.join(f'<li style="margin-bottom:4px">{s}</li>' for s in suspicious)
            sus_html = f'<ul style="margin:0;padding-left:20px;color:#fbbf24">{items}</ul>'
        else:
            sus_html = '<p style="color:#6b7280;margin:0">No suspicious activity detected during the journey.</p>'

        # Build nearby POIs HTML
        def poi_section(title, icon, items):
            if not items:
                return f'<tr><td colspan="3" style="padding:6px 12px;color:#6b7280">{icon} No {title.lower()} found nearby</td></tr>'
            rows = ''.join(
                f'<tr>'
                f'<td style="padding:4px 12px">{icon} {i.get("name","Unknown")}</td>'
                f'<td style="padding:4px 12px">{i.get("distance_m","?")}m</td>'
                f'<td style="padding:4px 12px">{i.get("phone","") or i.get("website","") or "—"}</td>'
                f'</tr>'
                for i in items[:5]
            )
            return rows

        poi_html = f'''
        <tr><td colspan="3" style="padding:8px 12px;background:#1e293b;font-weight:700;color:#e2e8f0;border-radius:4px">🚔 Police / Emergency Services</td></tr>
        {poi_section("Police stations", "🚔", pois.get("police", []))}
        <tr><td colspan="3" style="padding:8px 12px;background:#1e293b;font-weight:700;color:#e2e8f0">🏥 Hospitals / Medical</td></tr>
        {poi_section("Hospitals", "🏥", pois.get("hospitals", []))}
        <tr><td colspan="3" style="padding:8px 12px;background:#1e293b;font-weight:700;color:#e2e8f0">🍽️ Restaurants / Hotels</td></tr>
        {poi_section("Restaurants and hotels", "🍽️", pois.get("restaurants", []))}
        <tr><td colspan="3" style="padding:8px 12px;background:#1e293b;font-weight:700;color:#e2e8f0">🏪 Nearby Shops</td></tr>
        {poi_section("Shops", "🏪", pois.get("shops", []))}
        '''

        avg_pace_str = f'{avg_pace:.1f} min/km' if avg_pace else 'Unavailable'
        trip_km_str  = f'{trip_distance_km:.2f} km' if trip_distance_km else 'Unavailable'

        # Build HTML email body
        html_body = f"""<!DOCTYPE html>
<html>
<head><meta charset="utf-8"><title>EMERGENCY SOS Alert</title></head>
<body style="margin:0;padding:0;background:#0f172a;font-family:'Segoe UI',Arial,sans-serif;color:#e2e8f0">
<table width="100%" cellpadding="0" cellspacing="0" style="background:#0f172a">
<tr><td align="center" style="padding:24px 16px">
<table width="600" cellpadding="0" cellspacing="0" style="background:#1e2a3a;border-radius:16px;overflow:hidden;box-shadow:0 8px 32px rgba(0,0,0,0.5)">

  <!-- HEADER -->
  <tr><td style="background:linear-gradient(135deg,#dc2626,#7f1d1d);padding:28px 32px;text-align:center">
    <div style="font-size:48px;line-height:1">🚨</div>
    <h1 style="margin:12px 0 4px;color:white;font-size:28px;letter-spacing:1px">EMERGENCY SOS ALERT</h1>
    <p style="margin:0;color:#fca5a5;font-size:14px">Women Safety EPS — Automated Emergency Notification</p>
    <p style="margin:8px 0 0;color:#fca5a5;font-size:13px">{now_str}</p>
  </td></tr>

  <!-- CRITICAL ALERT BOX -->
  <tr><td style="padding:24px 32px">
    <div style="background:#7f1d1d;border:1px solid #dc2626;border-radius:12px;padding:18px 22px;margin-bottom:24px">
      <p style="margin:0;font-size:16px;font-weight:700;color:#fca5a5">⚠️ URGENT: A user of Women Safety EPS has triggered an emergency SOS.</p>
      <p style="margin:8px 0 0;color:#fca5a5;font-size:14px">Trigger reason: <strong>{reason}</strong></p>
    </div>

    <!-- STATUS GRID -->
    <table width="100%" cellpadding="0" cellspacing="0" style="margin-bottom:24px">
      <tr>
        <td width="50%" style="padding:0 8px 16px 0">
          <div style="background:#1e293b;border-radius:12px;padding:16px;border:1px solid #334155">
            <div style="color:#94a3b8;font-size:11px;text-transform:uppercase;letter-spacing:1px;margin-bottom:6px">📍 Last Known Location</div>
            <div style="font-size:16px;font-weight:700;color:white">{loc_name}</div>
            <a href="{maps_link}" style="color:#818cf8;font-size:12px;text-decoration:none">📌 Open in Google Maps →</a>
          </div>
        </td>
        <td width="50%" style="padding:0 0 16px 8px">
          <div style="background:#1e293b;border-radius:12px;padding:16px;border:1px solid #334155">
            <div style="color:#94a3b8;font-size:11px;text-transform:uppercase;letter-spacing:1px;margin-bottom:6px">🛡️ Area Safety Score</div>
            <div style="font-size:16px;font-weight:700;color:{'#ef4444' if safety=='UNSAFE' else '#f59e0b' if safety=='CAUTION' else '#22c55e'}">{safety}</div>
            <div style="color:#64748b;font-size:12px">AI-analyzed segment safety</div>
          </div>
        </td>
      </tr>
      <tr>
        <td style="padding:0 8px 16px 0">
          <div style="background:#1e293b;border-radius:12px;padding:16px;border:1px solid #334155">
            <div style="color:#94a3b8;font-size:11px;text-transform:uppercase;letter-spacing:1px;margin-bottom:6px">📴 Offline Since</div>
            <div style="font-size:16px;font-weight:700;color:#fb923c">{offline_duration_str}</div>
            <div style="color:#64748b;font-size:12px">Last seen: {offline_since or 'Unknown'}</div>
          </div>
        </td>
        <td style="padding:0 0 16px 8px">
          <div style="background:#1e293b;border-radius:12px;padding:16px;border:1px solid #334155">
            <div style="color:#94a3b8;font-size:11px;text-transform:uppercase;letter-spacing:1px;margin-bottom:6px">🚶 Journey Stats</div>
            <div style="font-size:14px;color:white">Distance: <strong>{trip_km_str}</strong></div>
            <div style="font-size:14px;color:white">Duration: <strong>{journey_duration_str}</strong></div>
            <div style="font-size:14px;color:white">Avg pace: <strong>{avg_pace_str}</strong></div>
          </div>
        </td>
      </tr>
    </table>

    <!-- ALL CONTACTS -->
    <div style="margin-bottom:24px">
      <h3 style="margin:0 0 12px;color:#a78bfa;font-size:16px">👥 All Emergency Contacts Notified</h3>
      <table width="100%" style="border-collapse:collapse;background:#1e293b;border-radius:8px;overflow:hidden">
        <tr style="background:#312e81">
          <th style="padding:8px 12px;text-align:left;color:#c4b5fd;font-size:12px">Name</th>
          <th style="padding:8px 12px;text-align:left;color:#c4b5fd;font-size:12px">Phone</th>
          <th style="padding:8px 12px;text-align:left;color:#c4b5fd;font-size:12px">Email</th>
        </tr>
        {all_contacts_rows}
      </table>
    </div>

    <!-- SUSPICIOUS ACTIVITY -->
    <div style="margin-bottom:24px;background:#1e293b;border:1px solid #78350f;border-radius:12px;padding:18px">
      <h3 style="margin:0 0 10px;color:#fbbf24;font-size:15px">🔍 Suspicious Activity Detected</h3>
      {sus_html}
    </div>

    <!-- NEARBY PLACES -->
    <div style="margin-bottom:24px">
      <h3 style="margin:0 0 12px;color:#34d399;font-size:16px">📌 Nearby Places (Within 1km)</h3>
      <table width="100%" style="border-collapse:collapse;background:#1e293b;border-radius:8px;overflow:hidden;font-size:13px">
        <tr style="background:#064e3b">
          <th style="padding:8px 12px;text-align:left;color:#6ee7b7;font-size:12px">Place</th>
          <th style="padding:8px 12px;text-align:left;color:#6ee7b7;font-size:12px">Distance</th>
          <th style="padding:8px 12px;text-align:left;color:#6ee7b7;font-size:12px">Contact / Info</th>
        </tr>
        {poi_html}
      </table>
    </div>

    <!-- ACTION BUTTONS -->
    <div style="text-align:center;margin:28px 0">
      <a href="{maps_link}" style="display:inline-block;background:#dc2626;color:white;padding:14px 32px;border-radius:12px;text-decoration:none;font-weight:700;font-size:16px;margin:0 8px">📍 Open Live Location</a>
      <a href="tel:100" style="display:inline-block;background:#1e40af;color:white;padding:14px 32px;border-radius:12px;text-decoration:none;font-weight:700;font-size:16px;margin:0 8px">🚔 Call Police (100)</a>
    </div>

    <!-- FOOTER -->
    <div style="border-top:1px solid #334155;padding-top:16px;text-align:center;color:#475569;font-size:12px">
      <p style="margin:0">This is an automated emergency alert from <strong>Women Safety EPS</strong>.</p>
      <p style="margin:4px 0 0">If this is a false alarm, the user will update their status when safe.</p>
    </div>
  </td></tr>

</table>
</td></tr>
</table>
</body>
</html>"""

        # Send to all contacts with email addresses
        emails_sent = []
        errors = []
        for contact in contacts:
            recipient = (contact.get('email') or '').strip()
            if not recipient:
                continue
            ok, err = self._send_mailjet_email(
                to_email=recipient,
                to_name=contact.get('name', recipient),
                subject=f'🚨 EMERGENCY SOS — {loc_name} — {now_str}',
                html=html_body
            )
            if ok:
                emails_sent.append(recipient)
            else:
                errors.append({'email': recipient, 'error': err})

        return self._json_response(200, {
            'sent': len(emails_sent),
            'emails': emails_sent,
            'errors': errors
        })

    def _send_mailjet_email(self, to_email, to_name, subject, html):
        """Send an email via Mailjet HTTP API (works natively on Render).
        No custom domain needed — sends from verified GMAIL_USER.
        """
        import base64
        if MAILJET_SECRET_KEY == 'PASTE_YOUR_SECRET_KEY_HERE':
            print('  ⚠️  Mailjet Secret Key not configured in server.py!')
            return False, 'Mailjet Secret Key not set'

        mailjet_url = 'https://api.mailjet.com/v3.1/send'
        payload = json.dumps({
            "Messages": [{
                "From": {
                    "Email": GMAIL_USER,
                    "Name": SOS_FROM_NAME
                },
                "To": [{
                    "Email": to_email,
                    "Name": to_name
                }],
                "Subject": subject,
                "TextPart": "EMERGENCY SOS ALERT! Please open this email in an HTML-capable client for live location and emergency contacts.",
                "HTMLPart": html
            }]
        }).encode('utf-8')

        # HTTP Basic Auth header: base64(api_key:secret_key)
        auth_str = f"{MAILJET_API_KEY}:{MAILJET_SECRET_KEY}"
        b64_auth = base64.b64encode(auth_str.encode('utf-8')).decode('ascii')

        req = urllib.request.Request(
            mailjet_url,
            data=payload,
            headers={
                'Content-Type': 'application/json',
                'Authorization': f'Basic {b64_auth}'
            },
            method='POST'
        )
        try:
            with urllib.request.urlopen(req, timeout=15, context=ssl_ctx) as resp:
                print(f'  ✅ Mailjet SOS email sent to {to_email}')
                return True, None
        except urllib.error.HTTPError as e:
            err_body = e.read().decode('utf-8', errors='replace')
            print(f'  ⚠️ Mailjet HTTP error {e.code}: {err_body}')
            return False, f'HTTP {e.code}: {err_body[:200]}'
        except Exception as e:
            print(f'  ⚠️ Mailjet exception: {e}')
            return False, str(e)

    def _fetch_nearby_pois(self, lat, lng, radius_m=1000):
        """
        Fetch nearby POIs (police, hospitals, restaurants, shops) via Overpass API.
        Returns dict: { police: [...], hospitals: [...], restaurants: [...], shops: [...] }
        """
        if lat is None or lng is None:
            return {}

        def haversine_m(lat1, lon1, lat2, lon2):
            R = 6371000
            phi1, phi2 = map(lambda x: x * 3.14159 / 180, [lat1, lat2])
            dphi = (lat2 - lat1) * 3.14159 / 180
            dlam = (lon2 - lon1) * 3.14159 / 180
            a = (dphi/2)**2 + (dlam/2)**2  # simplified flat-earth
            return int(R * (dphi**2 + dlam**2)**0.5)

        overpass_query = f"""
[out:json][timeout:10];
(
  node["amenity"="police"](around:{radius_m},{lat},{lng});
  node["amenity"="hospital"](around:{radius_m},{lat},{lng});
  node["amenity"="clinic"](around:{radius_m},{lat},{lng});
  node["amenity"="restaurant"](around:{radius_m},{lat},{lng});
  node["amenity"="hotel"](around:{radius_m},{lat},{lng});
  node["shop"](around:{radius_m},{lat},{lng});
);
out body;"""

        try:
            payload = f'data={urllib.parse.quote(overpass_query)}'.encode()
            req = urllib.request.Request(
                'https://overpass-api.de/api/interpreter',
                data=payload,
                headers={'Content-Type': 'application/x-www-form-urlencoded',
                         'User-Agent': 'WomenSafetyEPS/1.0'},
                method='POST'
            )
            with urllib.request.urlopen(req, timeout=12, context=ssl_ctx) as resp:
                result = json.loads(resp.read())
        except Exception as e:
            print(f'  ⚠️ Overpass error: {e}')
            return {}

        pois = {'police': [], 'hospitals': [], 'restaurants': [], 'shops': []}
        for el in result.get('elements', []):
            tags = el.get('tags', {})
            name = tags.get('name', tags.get('amenity', 'Unknown').title())
            phone = tags.get('phone', tags.get('contact:phone', tags.get('website', '')))
            elat = el.get('lat', lat)
            elon = el.get('lon', lng)
            dist = haversine_m(float(lat), float(lng), float(elat), float(elon))
            entry = {'name': name, 'phone': phone, 'distance_m': dist}
            amenity = tags.get('amenity', '')
            shop = tags.get('shop', '')
            if amenity == 'police':
                pois['police'].append(entry)
            elif amenity in ('hospital', 'clinic'):
                pois['hospitals'].append(entry)
            elif amenity in ('restaurant', 'hotel', 'cafe', 'bar'):
                pois['restaurants'].append(entry)
            elif shop:
                pois['shops'].append(entry)

        # Sort by distance
        for k in pois:
            pois[k].sort(key=lambda x: x['distance_m'])
        return pois

    # ==============================
    # ORS PROXY (routing + geocode)
    # ==============================
    def _proxy_ors_get(self):
        try:
            ors_path = self.path[4:]
            url = f"{ORS_BASE}{ors_path}"
            req = urllib.request.Request(url)
            req.add_header('Authorization', ORS_API_KEY)
            req.add_header('User-Agent', 'WomenSafetyEPS/1.0')
            with urllib.request.urlopen(req, timeout=30, context=ssl_ctx) as resp:
                data = resp.read()
                self.send_response(200)
                self.send_header('Content-Type', 'application/json')
                self._cors_headers()
                self.end_headers()
                self.wfile.write(data)
        except urllib.error.HTTPError as e:
            self._send_error_response(e.code, e.read().decode('utf-8', errors='replace'))
        except Exception as e:
            self._send_error_response(500, str(e))

    def _proxy_ors_post(self):
        try:
            ors_path = self.path[4:]
            url = f"{ORS_BASE}{ors_path}"
            content_len = int(self.headers.get('Content-Length', 0))
            body = self.rfile.read(content_len) if content_len > 0 else b''
            req = urllib.request.Request(url, data=body, method='POST')
            req.add_header('Content-Type', 'application/json')
            req.add_header('Authorization', ORS_API_KEY)
            req.add_header('User-Agent', 'WomenSafetyEPS/1.0')
            with urllib.request.urlopen(req, timeout=30, context=ssl_ctx) as resp:
                data = resp.read()
                self.send_response(200)
                self.send_header('Content-Type', 'application/json')
                self._cors_headers()
                self.end_headers()
                self.wfile.write(data)
        except urllib.error.HTTPError as e:
            self._send_error_response(e.code, e.read().decode('utf-8', errors='replace'))
        except Exception as e:
            self._send_error_response(500, str(e))

    # ==============================
    # WEB SEARCH PROXY (Multi-Source, Cached)
    # ==============================
    _search_cache = {}  # Server-side cache: query → results

    def _handle_search(self):
        """Search multiple sources with server-side caching."""
        try:
            parsed = urllib.parse.urlparse(self.path)
            params = urllib.parse.parse_qs(parsed.query)
            query = params.get('q', [''])[0]

            if not query:
                self._send_json(400, {"error": "Missing 'q' parameter"})
                return

            # Check server-side cache first
            if query in SafetyHandler._search_cache:
                cached = SafetyHandler._search_cache[query]
                print(f"  ⚡ CACHE HIT: {len(cached)} results for: {query[:50]}...")
                self._send_json(200, {"query": query, "results": cached})
                return

            all_results = []

            # Source 1: DuckDuckGo Lite (web results)
            try:
                ddg_results = self._search_ddg_lite(query)
                all_results.extend(ddg_results)
                print(f"    🔎 DDG Lite: {len(ddg_results)} results")
            except Exception as e:
                print(f"  ⚠️  DDG Lite error: {e}")

            # Source 2: Google News RSS Feed (real news articles)
            try:
                news_results = self._search_google_news_rss(query)
                all_results.extend(news_results)
                print(f"    📰 Google News: {len(news_results)} results")
            except Exception as e:
                print(f"  ⚠️  Google News RSS error: {e}")

            # Source 3: Bing News RSS (TOI, NDTV, The Hindu, Indian Express, etc.)
            try:
                bing_results = self._search_bing_news_rss(query)
                all_results.extend(bing_results)
                print(f"    📰 Bing News: {len(bing_results)} results")
            except Exception as e:
                print(f"  ⚠️  Bing News RSS error: {e}")

            # Source 4: Wikipedia (limited to 2 — prefer real news)
            try:
                wiki_results = self._search_wikipedia(query)
                all_results.extend(wiki_results[:2])
                print(f"    📖 Wikipedia: {len(wiki_results[:2])} results")
            except Exception as e:
                print(f"  ⚠️  Wikipedia error: {e}")

            # Deduplicate by URL
            seen = set()
            unique = []
            for r in all_results:
                if r['url'] not in seen:
                    seen.add(r['url'])
                    unique.append(r)

            print(f"  📊 Search returned {len(unique)} unique results for: {query[:60]}...")
            SafetyHandler._search_cache[query] = unique  # Cache for future requests
            self._send_json(200, {"query": query, "results": unique})

        except Exception as e:
            self._send_json(500, {"error": str(e)})

    def _search_ddg_lite(self, query):
        """Scrape DuckDuckGo Lite (lite.duckduckgo.com) for web links."""
        results = []
        try:
            data = urllib.parse.urlencode({'q': query}).encode('utf-8')
            req = urllib.request.Request('https://lite.duckduckgo.com/lite/', data=data, method='POST')
            req.add_header('User-Agent', 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36')
            req.add_header('Content-Type', 'application/x-www-form-urlencoded')

            with urllib.request.urlopen(req, timeout=15, context=ssl_ctx) as resp:
                html = resp.read().decode('utf-8', errors='replace')

            # DDG Lite uses SINGLE quotes: class='result-link'
            links = re.findall(
                r'<a\s+rel=["\']nofollow["\']\s+href=["\']([^"\']+)["\']\s+class=["\']result-link["\']>(.*?)</a>',
                html, re.DOTALL
            )
            
            # Snippets: <td class='result-snippet'>...</td>
            snippets = re.findall(
                r'<td\s+class=["\']result-snippet["\']>(.*?)</td>',
                html, re.DOTALL
            )

            for i, (href, title) in enumerate(links[:10]):
                clean_title = re.sub(r'<[^>]+>', '', title).strip()
                clean_snippet = re.sub(r'<[^>]+>', '', snippets[i]).strip() if i < len(snippets) else ''
                
                if clean_title:
                    results.append({
                        "title": clean_title,
                        "url": href,
                        "snippet": clean_snippet[:500],
                        "source": "DuckDuckGo"
                    })
        except Exception as e:
            print(f"  ⚠️  DDG Lite scraping error: {e}")

        return results

    def _search_google_news_rss(self, query):
        """Fetch Google News RSS feed for real news articles with links."""
        results = []
        try:
            rss_url = f"https://news.google.com/rss/search?q={urllib.parse.quote(query)}&hl=en-IN&gl=IN&ceid=IN:en"
            req = urllib.request.Request(rss_url)
            req.add_header('User-Agent', 'WomenSafetyEPS/1.0')

            with urllib.request.urlopen(req, timeout=10, context=ssl_ctx) as resp:
                xml_data = resp.read().decode('utf-8', errors='replace')

            # Parse RSS XML with regex (no lxml dependency)
            items = re.findall(r'<item>(.*?)</item>', xml_data, re.DOTALL)
            for item_xml in items[:8]:
                title_match = re.search(r'<title>(.*?)</title>', item_xml, re.DOTALL)
                link_match = re.search(r'<link/?\s*>(.*?)<', item_xml, re.DOTALL)
                if not link_match:
                    link_match = re.search(r'<link>(.*?)</link>', item_xml, re.DOTALL)
                desc_match = re.search(r'<description>(.*?)</description>', item_xml, re.DOTALL)
                source_match = re.search(r'<source[^>]*>(.*?)</source>', item_xml, re.DOTALL)
                pub_match = re.search(r'<pubDate>(.*?)</pubDate>', item_xml, re.DOTALL)

                if title_match and link_match:
                    title = re.sub(r'<!\[CDATA\[(.*?)\]\]>', r'\1', title_match.group(1)).strip()
                    title = re.sub(r'<[^>]+>', '', title).strip()
                    link = link_match.group(1).strip()
                    
                    # Clean description
                    desc = ''
                    if desc_match:
                        desc = re.sub(r'<!\[CDATA\[(.*?)\]\]>', r'\1', desc_match.group(1))
                        desc = re.sub(r'<[^>]+>', '', desc).strip()[:500]
                    
                    source_name = source_match.group(1).strip() if source_match else 'Google News'
                    pub_date = pub_match.group(1).strip() if pub_match else ''

                    results.append({
                        "title": f"[{source_name}] {title}",
                        "url": link,
                        "snippet": f"{desc} ({pub_date})" if pub_date else desc,
                        "source": source_name
                    })
        except Exception as e:
            print(f"  ⚠️  Google News RSS error: {e}")

        return results

    def _search_bing_news_rss(self, query):
        """Fetch Bing News RSS — gets real Indian newspaper articles (TOI, NDTV, The Hindu, etc.)."""
        results = []
        try:
            rss_url = f"https://www.bing.com/news/search?q={urllib.parse.quote(query)}&format=rss"
            req = urllib.request.Request(rss_url)
            req.add_header('User-Agent', 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36')
            
            with urllib.request.urlopen(req, timeout=10, context=ssl_ctx) as resp:
                xml_data = resp.read().decode('utf-8', errors='replace')
            
            items = re.findall(r'<item>(.*?)</item>', xml_data, re.DOTALL)
            for item_xml in items[:8]:
                title_match = re.search(r'<title>(.*?)</title>', item_xml, re.DOTALL)
                link_match = re.search(r'<link>(.*?)</link>', item_xml, re.DOTALL)
                desc_match = re.search(r'<description>(.*?)</description>', item_xml, re.DOTALL)
                source_match = re.search(r'<news:Source>(.*?)</news:Source>', item_xml, re.DOTALL)
                if not source_match:
                    source_match = re.search(r'source[^>]*>(.*?)</source', item_xml, re.DOTALL)
                pub_match = re.search(r'<pubDate>(.*?)</pubDate>', item_xml, re.DOTALL)
                
                if title_match and link_match:
                    title = re.sub(r'<!\[CDATA\[(.*?)\]\]>', r'\1', title_match.group(1)).strip()
                    title = re.sub(r'<[^>]+>', '', title).strip()
                    link = re.sub(r'<!\[CDATA\[(.*?)\]\]>', r'\1', link_match.group(1)).strip()
                    desc = ''
                    if desc_match:
                        desc = re.sub(r'<!\[CDATA\[(.*?)\]\]>', r'\1', desc_match.group(1)).strip()
                        desc = re.sub(r'<[^>]+>', '', desc).strip()[:500]
                    
                    source_name = source_match.group(1).strip() if source_match else 'Bing News'
                    pub_date = pub_match.group(1).strip() if pub_match else ''
                    
                    results.append({
                        "title": f"[{source_name}] {title}",
                        "url": link,
                        "snippet": f"{desc} ({pub_date})" if pub_date else desc,
                        "source": source_name
                    })
        except Exception as e:
            print(f"  ⚠️  Bing News RSS error: {e}")
        
        return results

    def _search_wikipedia(self, query):
        """Search Wikipedia API for relevant articles."""
        results = []
        search_url = f"https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch={urllib.parse.quote(query)}&format=json&srlimit=3"
        req = urllib.request.Request(search_url)
        req.add_header('User-Agent', 'WomenSafetyEPS/1.0')

        with urllib.request.urlopen(req, timeout=10, context=ssl_ctx) as resp:
            data = json.loads(resp.read().decode('utf-8'))

        if 'query' in data and 'search' in data['query']:
            for item in data['query']['search'][:3]:
                snippet = re.sub(r'<[^>]+>', '', item.get('snippet', ''))
                results.append({
                    "title": f"[Wikipedia] {item['title']}",
                    "url": f"https://en.wikipedia.org/wiki/{item['title'].replace(' ', '_')}",
                    "snippet": snippet[:500],
                    "source": "Wikipedia"
                })
        return results

    # ==============================
    # OVERPASS POI PROXY (Bulk Analysis for Speed)
    # ==============================
    def _handle_places_bulk(self, coords):
        """Fetch POIs for an array of coordinates in ONE single Overpass query."""
        if not coords:
            self._send_json(400, {"error": "Missing coordinates"})
            return

        # Build one giant Overpass query covering all points
        query_parts = ["[out:json][timeout:25];\n("]
        for c in coords:
            lat, lng = c[0], c[1]
            query_parts.append(f'node["amenity"="bar"](around:1000,{lat},{lng});')
            query_parts.append(f'node["amenity"="pub"](around:1000,{lat},{lng});')
            query_parts.append(f'node["shop"="alcohol"](around:1000,{lat},{lng});')
            query_parts.append(f'node["amenity"="police"](around:2500,{lat},{lng});')
            query_parts.append(f'node["amenity"="hospital"](around:2500,{lat},{lng});')
        query_parts.append(");\nout body;")
        overpass_query = "\n".join(query_parts)
        
        try:
            req = urllib.request.Request(
                "https://overpass-api.de/api/interpreter",
                data=overpass_query.encode('utf-8'),
                method='POST'
            )
            req.add_header('User-Agent', 'WomenSafetyEPS/1.0')
            
            with urllib.request.urlopen(req, timeout=25, context=ssl_ctx) as resp:
                data = json.loads(resp.read().decode('utf-8'))
                
            # Initialize results array
            results = [{"bars_and_pubs": 0, "alcohol_shops": 0, "police_stations": 0, "hospitals": 0} for _ in coords]
            
            import math
            def haversine(lat1, lon1, lat2, lon2):
                R = 6371; dLat = math.radians(lat2-lat1); dLon = math.radians(lon2-lon1)
                a = math.sin(dLat/2)*math.sin(dLat/2) + math.cos(math.radians(lat1))*math.cos(math.radians(lat2))*math.sin(dLon/2)*math.sin(dLon/2)
                return R * 2 * math.atan2(math.sqrt(a), math.sqrt(1-a))

            # Map POIs back to segments
            for element in data.get('elements', []):
                e_lat = element.get('lat')
                e_lon = element.get('lon')
                tags = element.get('tags', {})
                if not e_lat or not e_lon: continue

                for i, (c_lat, c_lng) in enumerate(coords):
                    dist_km = haversine(e_lat, e_lon, c_lat, c_lng)
                    is_risk = tags.get('amenity') in ['bar', 'pub'] or tags.get('shop') == 'alcohol'
                    is_safe = tags.get('amenity') in ['police', 'hospital']
                    
                    if (is_risk and dist_km <= 1.0) or (is_safe and dist_km <= 2.5):
                        if tags.get('amenity') in ['bar', 'pub']:
                            results[i]['bars_and_pubs'] += 1
                        elif tags.get('shop') == 'alcohol':
                            results[i]['alcohol_shops'] += 1
                        elif tags.get('amenity') == 'police':
                            results[i]['police_stations'] += 1
                        elif tags.get('amenity') == 'hospital':
                            results[i]['hospitals'] += 1
                            
            self._send_json(200, results)

        except Exception as e:
            print(f"  ⚠️  Overpass Bulk API error: {e}")
            empty_results = [{"bars_and_pubs": 0, "alcohol_shops": 0, "police_stations": 0, "hospitals": 0} for _ in coords]
            self._send_json(200, empty_results)

    # ==============================
    # NOMINATIM GEOCODING PROXY
    # ==============================
    def _handle_geocode(self):
        """Proxy geocoding requests to Nominatim to avoid CORS and set User-Agent."""
        query_params = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
        q = query_params.get('q', [''])[0]
        
        if not q:
            self._send_json(400, {"error": "Missing query parameter"})
            return

        url = f"https://nominatim.openstreetmap.org/search?format=json&q={urllib.parse.quote(q)}&limit=5&countrycodes=in&addressdetails=1"
        try:
            req = urllib.request.Request(url)
            req.add_header('User-Agent', 'WomenSafetyEPS/1.0')
            with urllib.request.urlopen(req, timeout=10, context=ssl_ctx) as resp:
                data = json.loads(resp.read().decode('utf-8'))
                
            results = []
            for item in data:
                display_parts = item.get('display_name', '').split(',')
                name = ', '.join(display_parts[:3]).strip()
                region = ', '.join(display_parts[3:5]).strip()
                results.append({
                    "name": name,
                    "region": region,
                    "lat": float(item.get('lat', 0)),
                    "lng": float(item.get('lon', 0))
                })
                
            self._send_json(200, results)
        except Exception as e:
            print(f"  ⚠️  Nominatim API error: {e}")
            self._send_json(500, {"error": str(e)})

    def _handle_reverse_geocode(self):
        """Reverse geocode lat/lng to get actual street/road name using Photon (Komoot).
        Photon is built on Nominatim but allows higher concurrency for free without rigid 1 req/s limits.
        """
        query_params = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
        lat = query_params.get('lat', [''])[0]
        lng = query_params.get('lng', [''])[0]
        
        if not lat or not lng:
            self._send_json(400, {"error": "Missing coordinates"})
            return

        url = f"https://photon.komoot.io/reverse?lat={lat}&lon={lng}"
        try:
            req = urllib.request.Request(url)
            req.add_header('User-Agent', 'WomenSafetyEPS/1.0')
            with urllib.request.urlopen(req, timeout=10, context=ssl_ctx) as resp:
                data = json.loads(resp.read().decode('utf-8'))
                
            features = data.get('features', [])
            if not features:
                self._send_json(200, {"road": "", "suburb": "", "city": "", "state": "", "display_name": ""})
                return
                
            props = features[0].get('properties', {})
            
            # Extract most precise names available
            road = props.get('name', props.get('street', ''))
            suburb = props.get('district', props.get('locality', ''))
            city = props.get('city', props.get('county', ''))
            state_nm = props.get('state', '')
            
            # If road is empty but we have a district, use district as road
            if not road and suburb:
                road = suburb
                suburb = ''
                
            display_name = f"{road}, {city}".strip(', ') if road else f"{suburb}, {city}".strip(', ')
                
            result = {
                "road": road,
                "suburb": suburb,
                "city": city,
                "state": state_nm,
                "display_name": display_name
            }
            self._send_json(200, result)
        except Exception as e:
            print(f"  ⚠️  Photon Reverse geocode error: {e}")
            self._send_json(200, {"road": "", "suburb": "", "city": "", "state": "", "display_name": ""})

    # ==============================
    # DEEPSEEK AI ANALYSIS PROXY
    # ==============================
    def _handle_analyze(self):
        """Send segment data to DeepSeek-V3.2 for safety classification."""
        try:
            content_len = int(self.headers.get('Content-Length', 0))
            body = json.loads(self.rfile.read(content_len).decode('utf-8'))

            road_name = body.get('road_name', 'Unknown Road')
            web_data = body.get('web_data', [])
            poi_data = body.get('poi_data', {})
            segment_id = body.get('segment_id', 'unknown')
            travel_hour = body.get('travel_hour', -1)  # 0-23, -1 means use current

            # Determine time context
            import datetime
            if travel_hour < 0:
                travel_hour = datetime.datetime.now().hour
            is_night = travel_hour >= 18 or travel_hour < 6  # 6PM to 6AM = night/dark
            is_late_night = travel_hour >= 22 or travel_hour < 4  # 10PM to 4AM = late night
            is_evening = travel_hour >= 18 and travel_hour < 20  # 6PM to 8PM = dusk/evening
            
            # 12-hour AM/PM format
            ampm = 'AM' if travel_hour < 12 else 'PM'
            display_hour = travel_hour % 12
            if display_hour == 0: display_hour = 12
            time_label = f"{display_hour}:00 {ampm}"
            
            if is_late_night:
                time_context = f"⚠️ LATE NIGHT ({time_label}): Streets are deserted, shops closed, minimal visibility. Even normally safe areas become risky. Police response times are longer. This is the most dangerous time for women traveling alone."
            elif is_night and not is_evening:
                time_context = f"🌙 NIGHT TIME ({time_label}): Dark outside, reduced visibility, fewer people on streets, many shops closed. Areas near bars become riskier as drunk people appear. Isolated stretches with no street lights are dangerous."
            elif is_evening:
                time_context = f"🌆 EVENING ({time_label}): Getting dark, visibility reducing. Streets are still somewhat active but will empty soon. This is a transitional period - areas without street lights and police become risky."
            else:
                time_context = f"☀️ DAYTIME ({time_label}): Normal visibility, people around, shops open. Generally safer. Even areas with some crime history are manageable during busy hours."

            # Build context from web data
            context_parts = []
            for idx, item in enumerate(web_data[:8], 1):
                context_parts.append(f"Source {idx}:\nTitle: {item.get('title', '')}\nContent: {item.get('snippet', '')[:400]}")
            context = "\n---\n".join(context_parts) if context_parts else "No web data available."

            # Build prompt with time awareness
            bars_count = poi_data.get('bars_and_pubs', 0)
            alcohol_count = poi_data.get('alcohol_shops', 0)
            police_count = poi_data.get('police_stations', 0)
            hospitals_count = poi_data.get('hospitals', 0)
            sources_count = len(web_data)

            prompt = f"""You are a practical, experienced local woman evaluating road safety in India. Make a balanced, realistic judgment — not paranoid, not naive.

LOCATION: {road_name}

TRAVEL TIME: {time_context}

INFRASTRUCTURE AROUND THIS SPOT:
- {bars_count} bars/pubs (risk: drunk people at night)
- {alcohol_count} liquor shops (risk: drunk people)
- {police_count} police stations (PROTECTIVE: you can run there if in danger)
- {hospitals_count} hospitals/clinics (PROTECTIVE: emergency help is available)

NEWS ARTICLES ABOUT THIS AREA ({sources_count} found):
{context}

CRITICAL RULES FOR YOUR JUDGMENT:
1. TIME IS EVERYTHING: If it is NIGHT (8PM-6AM), you must be MUCH stricter. A road that is SAFE at noon can be UNSAFE at midnight.
2. NO POLICE + NIGHT = DANGER: If there are 0 police stations nearby AND it is nighttime, this is a serious red flag. A woman alone cannot get help quickly.
3. CRIME NEWS + NIGHT + NO POLICE = UNSAFE: If news reports mention crimes against women in this district AND it is nighttime AND there are no police stations, classify as UNSAFE. Period.
4. ISOLATED HIGHWAY AT NIGHT = UNSAFE: Long stretches of highway (like NH roads) at night with no police, no hospitals = UNSAFE. These are where most highway crimes occur.
5. BARS + NIGHT = HIGH RISK: Even 1-2 bars at night means drunk men on the road. With no police nearby, this is UNSAFE.
6. DAYTIME IS FORGIVING: During the day, roads are generally safe if there are no ongoing dangers or heavy crime reports. Lack of police/hospitals during the daytime does NOT automatically make it CAUTION or UNSAFE if the area is otherwise normal.

CLASSIFICATION RULES:
- SAFE: Daytime with no specific crime risks or hazards. (Lack of police during the day is fine). At night, ONLY classify as SAFE if it's a very active, highly policed commercial center.
- CAUTION: Nighttime on a normal road (meaning you must be vigilant), OR Daytime with some known risks/isolated stretches.
- UNSAFE: Night + no police + crime reports or isolated highway, OR Any time + high risk elements (many bars/liquor) with crime news.
Respond ONLY with this JSON (no markdown, no thinking tags):
{{"safety_status": "SAFE|CAUTION|UNSAFE", "confidence": 0.0-1.0, "summary": "One natural sentence", "explanation": "2-3 sentences with critical reasoning about whether a woman alone would be safe HERE at THIS TIME, citing news sources and infrastructure", "keywords": ["keyword1"], "crime_types": ["type1"]}};"""

            # Call DeepSeek via NVIDIA
            deepseek_body = json.dumps({
                "model": DEEPSEEK_MODEL,
                "messages": [{"role": "user", "content": prompt}],
                "temperature": 0.3,
                "top_p": 0.95,
                "max_tokens": 1024
            }).encode('utf-8')

            req = urllib.request.Request(
                f"{NVIDIA_BASE_URL}/chat/completions",
                data=deepseek_body,
                method='POST'
            )
            req.add_header('Content-Type', 'application/json')
            req.add_header('Authorization', f'Bearer {NVIDIA_API_KEY}')
            req.add_header('User-Agent', 'WomenSafetyEPS/1.0')

            with urllib.request.urlopen(req, timeout=120, context=ssl_ctx) as resp:
                ai_response = json.loads(resp.read().decode('utf-8'))

            content = ai_response['choices'][0]['message']['content']

            # R1 models output thinking processes inside <think> tags. Strip them before parsing.
            content = re.sub(r'<think>.*?</think>', '', content, flags=re.DOTALL).strip()

            # Parse JSON from AI response
            json_match = re.search(r'\{.*\}', content, re.DOTALL)
            if json_match:
                decision = json.loads(json_match.group())
            else:
                decision = {
                    "safety_status": "UNKNOWN",
                    "confidence": 0.5,
                    "summary": content[:200],
                    "explanation": content[:500],
                    "keywords": [], "crime_types": []
                }

            # Add segment_id and sources count
            decision['segment_id'] = segment_id
            decision['sources_count'] = len(web_data)
            self._send_json(200, decision)

        except urllib.error.HTTPError as e:
            error_body = e.read().decode('utf-8', errors='replace')
            print(f"  ❌ DeepSeek API error {e.code}: {error_body[:200]}")
            self._send_json(e.code, {"error": f"AI service error: {error_body[:200]}"})
        except Exception as e:
            print(f"  ❌ Analysis error: {e}")
            self._send_json(500, {
                "segment_id": body.get('segment_id', 'unknown') if 'body' in dir() else 'unknown',
                "safety_status": "UNKNOWN", "confidence": 0.0,
                "summary": "Analysis unavailable", "explanation": str(e),
                "keywords": [], "crime_types": [], "sources_count": 0
            })

    # ---- Helpers ----
    def _send_json(self, status, data):
        body = json.dumps(data).encode('utf-8')
        self.send_response(status)
        self.send_header('Content-Type', 'application/json')
        self.send_header('Content-Length', len(body))
        self._cors_headers()
        self._finish_response(body)

    def _send_error_response(self, status, message):
        body = json.dumps({"error": message}).encode('utf-8')
        self.send_response(status)
        self.send_header('Content-Type', 'application/json')
        self.send_header('Content-Length', len(body))
        self._cors_headers()
        self._finish_response(body)

    def log_message(self, format, *args):
        msg = format % args
        if '200' in msg or '304' in msg:
            print(f"  ✅ {msg}")
        elif '404' in msg:
            print(f"  ⚠️  {msg}")
        elif '500' in msg:
            print(f"  ❌ {msg}")
        else:
            print(f"  📡 {msg}")


if __name__ == '__main__':
    print("=" * 55)
    print("🛡️  Women Safety EPS - Web Server")
    print("=" * 55)
    print(f"  📁 Serving:  {os.path.abspath(os.path.dirname(__file__))}")
    print(f"  🌐 Website:  http://localhost:{PORT}")
    print(f"  🗺️  ORS:      /ors/* → api.openrouteservice.org")
    print(f"  🔍 Search:   /api/search?q=... → DuckDuckGo")
    print(f"  🧠 AI:       /api/analyze → DeepSeek-V3.2")
    print("=" * 55)
    print("  Press Ctrl+C to stop\n")

    server = HTTPServer(('0.0.0.0', PORT), SafetyHandler)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\n  Server stopped.")
        server.server_close()
