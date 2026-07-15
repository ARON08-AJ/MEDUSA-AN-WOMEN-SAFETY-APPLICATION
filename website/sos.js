/* ============================================
   SOS MODULE - Emergency Contacts & Alerts
   EmailJS + WhatsApp + tel: for web version
   ============================================ */

// ============ EMERGENCY CONTACTS (localStorage) ============
const SOS = {
    contacts: [],
    sosTimer: null,
    sosCountdown: 10,
    alarmAudio: null,

    init() {
        this.bindEvents();
        this.renderContacts(); // Show empty list immediately
        // Note: loadContacts() is called by Auth after login
    },

    _authHeaders() {
        const token = (typeof Auth !== 'undefined' && Auth.token) ? Auth.token : null;
        return token ? { 'Content-Type': 'application/json', 'Authorization': `Bearer ${token}` }
                     : { 'Content-Type': 'application/json' };
    },

    _isLoggedIn() {
        return typeof Auth !== 'undefined' && !!Auth.token;
    },

    async loadContacts() {
        if (this._isLoggedIn()) {
            try {
                const res = await fetch('/api/contacts', { headers: this._authHeaders() });
                if (res.ok) {
                    this.contacts = await res.json();
                    this.renderContacts();
                    return;
                }
            } catch {}
        }
        // Fallback: localStorage
        try {
            this.contacts = JSON.parse(localStorage.getItem('sos_contacts') || '[]');
        } catch { this.contacts = []; }
        this.renderContacts();
    },

    saveContacts() {
        // Only used for localStorage fallback path
        if (!this._isLoggedIn()) {
            localStorage.setItem('sos_contacts', JSON.stringify(this.contacts));
        }
    },

    async addContact(name, phone, email) {
        if (!name || (!phone && !email)) {
            this.showValidationErrorPopup();
            return false;
        }
        if (this._isLoggedIn()) {
            try {
                const res = await fetch('/api/contacts', {
                    method: 'POST',
                    headers: this._authHeaders(),
                    body: JSON.stringify({ name: name.trim(), phone: phone.trim(), email: email.trim() })
                });
                if (res.ok) {
                    const contact = await res.json();
                    this.contacts.push(contact);
                    this.renderContacts();
                    return true;
                } else {
                    const err = await res.json();
                    alert(err.error || 'Could not save contact');
                    return false;
                }
            } catch { return false; }
        }
        // Fallback: localStorage
        this.contacts.push({
            id: Date.now().toString(36),
            name: name.trim(), phone: phone.trim(), email: email.trim(),
        });
        this.saveContacts();
        this.renderContacts();
        return true;
    },

    async removeContact(id) {
        if (this._isLoggedIn()) {
            try {
                await fetch(`/api/contacts/${id}`, { method: 'DELETE', headers: this._authHeaders() });
            } catch {}
        }
        this.contacts = this.contacts.filter(c => c.id !== id);
        this.saveContacts();
        this.renderContacts();
    },

    renderContacts() {
        const list = document.getElementById('contactsList');
        if (!list) return;

        if (this.contacts.length === 0) {
            list.innerHTML = '<p style="text-align:center; opacity:0.5; font-size:13px; font-family:Inter;">No emergency contacts added yet.</p>';
            return;
        }

        list.innerHTML = this.contacts.map(c => `
            <div class="contact-card" style="background: rgba(255,255,255,0.03); border: 1px solid rgba(255,255,255,0.08); border-radius: 16px; padding: 16px; margin-bottom: 12px; display: flex; justify-content: space-between; align-items: center; transition: all 0.3s ease;">
                <div class="contact-card-info" style="display: flex; flex-direction: column; gap: 4px;">
                    <span class="contact-card-name" style="font-family: 'Outfit'; font-weight: 700; font-size: 15px; color: white;">${escapeHtml(c.name)}</span>
                    <span class="contact-card-detail" style="font-family: 'Inter'; font-size: 12px; color: var(--text-med);">${escapeHtml(c.phone || 'No phone')} · ${escapeHtml(c.email || 'No email')}</span>
                </div>
                <div class="contact-card-actions" style="display: flex; gap: 8px;">
                    ${c.phone ? `<a href="tel:${c.phone}" style="text-decoration:none; background: rgba(16,185,129,0.1); border: 1px solid rgba(16,185,129,0.2); width: 32px; height: 32px; border-radius: 50%; display: flex; align-items: center; justify-content: center; font-size: 14px; color: #10b981;" title="Call">📞</a>` : ''}
                    <button onclick="SOS.removeContact('${c.id}')" style="background: rgba(239,68,68,0.1); border: 1px solid rgba(239,68,68,0.2); width: 32px; height: 32px; border-radius: 50%; display: flex; align-items: center; justify-content: center; font-size: 14px; color: #ef4444; cursor: pointer;" title="Remove">🗑️</button>
                </div>
            </div>
        `).join('');
    },

    bindEvents() {
        // Add Contact button — type='button' prevents any form submit default
        const btnAdd = document.getElementById('btnAddContact');
        if (btnAdd) {
            btnAdd.setAttribute('type', 'button');
            btnAdd.addEventListener('click', async (e) => {
                e.stopPropagation();
                const name = document.getElementById('contactName').value;
                const phone = document.getElementById('contactPhone').value;
                const email = document.getElementById('contactEmail').value;
                const ok = await this.addContact(name, phone, email);
                if (ok) {
                    document.getElementById('contactName').value = '';
                    document.getElementById('contactPhone').value = '';
                    document.getElementById('contactEmail').value = '';
                }
            });
        }

        // Prevent Enter key in contact inputs from bubbling to SOS button
        ['contactName', 'contactPhone', 'contactEmail'].forEach(id => {
            const el = document.getElementById(id);
            if (!el) return;
            el.addEventListener('keydown', (e) => {
                e.stopPropagation();  // never let key events escape the modal
                if (e.key === 'Enter') {
                    e.preventDefault();
                    document.getElementById('btnAddContact')?.click();
                }
            });
            el.addEventListener('keyup', e => e.stopPropagation());
            el.addEventListener('keypress', e => e.stopPropagation());
        });

        // Open/Close contacts modal — both header button and journey tracker button open it
        const btnOpen = document.getElementById('btnEmergencyContacts');
        const btnHeaderOpen = document.getElementById('btnHeaderContacts');
        const btnClose = document.getElementById('btnCloseContacts');
        const modal = document.getElementById('contactsModal');
        const openContacts = () => {
            modal?.classList.remove('hidden');
            // Refresh contact list when opening
            this.renderContacts();
        };
        if (btnOpen) btnOpen.addEventListener('click', openContacts);
        if (btnHeaderOpen) btnHeaderOpen.addEventListener('click', openContacts);
        if (btnClose) btnClose.addEventListener('click', () => modal?.classList.add('hidden'));
        if (modal) modal.addEventListener('click', (e) => { if (e.target === modal) modal.classList.add('hidden'); });

        // SOS Button
        const btnSOS = document.getElementById('btnSOS');
        if (btnSOS) btnSOS.addEventListener('click', () => this.showSOSOverlay('manual'));

        // I'm Safe button
        const btnSafe = document.getElementById('btnImSafe');
        if (btnSafe) btnSafe.addEventListener('click', () => this.cancelSOS());

        // Send Now button
        const btnSendNow = document.getElementById('btnSendNow');
        if (btnSendNow) btnSendNow.addEventListener('click', () => {
            this.cancelTimer();
            this.executeSOS('manual');
        });
    },

    // ============ SOS TRIGGER ============
    showSOSOverlay(reason) {
        const overlay = document.getElementById('sosOverlay');
        if (!overlay) return;

        this.cancelTimer(); // Prevent runaway negative countdown loops
        this.isExecutingSOS = false;

        overlay.classList.remove('hidden');
        this.sosCountdown = 10;
        document.getElementById('sosTimer').textContent = this.sosCountdown;

        const reasonText = reason === 'manual' ? 'You pressed the SOS button.'
            : reason === 'unsafe_no_ack' ? 'You entered an UNSAFE area and did not acknowledge.'
                : reason === 'gps_lost' ? 'Your GPS signal was lost for too long.'
                    : 'Emergency detected.';
        document.getElementById('sosMessage').textContent = reasonText + ' Your emergency contacts will receive your live location.';

        this.playAlarm();

        // Start countdown
        this.sosTimer = setInterval(() => {
            this.sosCountdown--;
            document.getElementById('sosTimer').textContent = this.sosCountdown;
            if (this.sosCountdown <= 0) {
                this.cancelTimer();
                this.executeSOS(reason);
            }
        }, 1000);
    },

    cancelSOS() {
        this.cancelTimer();
        this.stopAlarm();
        document.getElementById('sosOverlay')?.classList.add('hidden');
        document.getElementById('sosStatus').textContent = '';
    },

    cancelTimer() {
        if (this.sosTimer) { clearInterval(this.sosTimer); this.sosTimer = null; }
    },

    // ============ EXECUTE SOS ============
    async executeSOS(reason) {
        if (this.isExecutingSOS) return; // Prevent duplicate concurrent executions
        this.isExecutingSOS = true;
        this.cancelTimer();

        const statusEl = document.getElementById('sosStatus');

        if (this.contacts.length === 0) {
            statusEl.textContent = '⚠️ No emergency contacts! Add contacts first.';
            this.isExecutingSOS = false;
            return;
        }

        statusEl.textContent = '📡 Gathering location & nearby info...';

        // 1. Get current location
        const location = await this.getCurrentLocation();
        const lat = location?.lat ?? null;
        const lng = location?.lng ?? null;
        const mapsLink = location ? `https://www.google.com/maps?q=${lat},${lng}` : '#';

        // 2. Collect journey state from global `state`
        const currentSeg = state?.currentSegmentIndex ?? 0;
        const segInfo    = state?.segments?.[currentSeg];
        const loc_name   = segInfo?.location_name || 'Unknown location';
        const safetyResult = state?.analysisResults?.segment_results?.[currentSeg];
        const safety_status = safetyResult?.safety_status || 'UNKNOWN';

        // Suspicious activity: collect "unsafe" reasons from all segment results
        const suspicious_activity = [];
        if (state?.analysisResults?.segment_results) {
            state.analysisResults.segment_results.forEach(r => {
                if ((r.safety_status === 'UNSAFE' || r.safety_status === 'CAUTION') && r.explanation) {
                    suspicious_activity.push(`[${r.segment_name}] ${r.explanation}`);
                }
            });
        }

        // Journey timing
        const journey_start    = state?.journeyStartTime || null;
        const offline_since    = state?.offlineSince || null;

        // Travel stats
        const trip_distance_km = state?.tripDistanceKm || 0;
        const avg_pace_min_km  = (state?.avgPaceMinKm) || null;

        // 3. Send rich server-side email via Maileroo
        statusEl.textContent = '📧 Sending SOS emails...';
        let emailSent = 0;
        try {
            const res = await fetch('/api/sos/email', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    lat, lng,
                    location_name: loc_name,
                    safety_status,
                    reason: reason === 'manual' ? 'Manual SOS Button Pressed'
                          : reason === 'unsafe_no_ack' ? 'Entered UNSAFE area — no acknowledgement'
                          : reason === 'gps_lost' ? 'GPS signal lost for extended period'
                          : reason,
                    offline_since,
                    journey_start,
                    avg_pace_min_km,
                    trip_distance_km,
                    suspicious_activity,
                    contacts: this.contacts
                })
            });
            if (res.ok) {
                const data = await res.json();
                emailSent = data.sent || 0;
                if (emailSent > 0) {
                    statusEl.textContent = `📧 Email SOS sent to ${emailSent} contact(s) via Maileroo!`;
                } else if (data.errors?.length) {
                    statusEl.textContent = `⚠️ Email failed: ${data.errors[0]?.error || 'Unknown error'}`;
                }
            }
        } catch (err) {
            console.error('SOS email error:', err);
            statusEl.textContent = '⚠️ Email failed — trying WhatsApp fallback...';
        }

        // 4. WhatsApp deep-link for contacts with phone numbers
        const paceStr = avg_pace_min_km ? `${avg_pace_min_km.toFixed(1)} min/km` : 'N/A';
        const distStr = trip_distance_km ? `${trip_distance_km.toFixed(2)} km` : '0 km';
        
        // Use relative time for offline since
        let offlineStr = 'Online';
        if (offline_since) {
            const minOffline = Math.round((Date.now() - new Date(offline_since).getTime()) / 60000);
            offlineStr = minOffline > 0 ? `Unreachable for ~${minOffline} mins` : 'Just disconnected';
        }

        let waMessage = `🚨 EMERGENCY SOS 🚨\n\n` +
            `A Women Safety EPS user needs help!\n\n` +
            `📍 Location: ${loc_name}\n` +
            `🗺️ Map: ${mapsLink}\n\n` +
            `🛡️ Area Safety: ${safety_status}\n` +
            `⚠️ Reason: ${reason}\n\n` +
            `📊 JOURNEY STATS:\n` +
            `• Distance: ${distStr}\n` +
            `• Pace: ${paceStr}\n` +
            `• Signal: ${offlineStr}\n\n`;

        if (suspicious_activity.length > 0) {
            waMessage += `🚨 RISKS FOUND:\n` + suspicious_activity.map(s => `• ${s}`).join('\n') + `\n\n`;
        }

        waMessage += `Call 100 for Police or 108 for Medical Emergency!\n\n` +
            `All contacts notified:\n` +
            this.contacts.map(c => `• ${c.name}: ${c.phone || c.email || 'N/A'}`).join('\n');

        let waSent = 0;
        for (const contact of this.contacts) {
            if (contact.phone) {
                this.openWhatsApp(contact.phone, waMessage);
                waSent++;
                await new Promise(r => setTimeout(r, 600)); // stagger WA opens
            }
        }

        // 5. Final status
        const total = emailSent + waSent;
        statusEl.textContent = total > 0
            ? `✅ SOS sent to ${total} contact(s)! 📧 ${emailSent} email(s) + 💬 ${waSent} WhatsApp(s). Help is on the way!`
            : `⚠️ Could not send automatically. Please call 100 (Police) or 108 (Ambulance) now!`;

        setTimeout(() => {
            statusEl.textContent += '\n\nTap "I\'m Safe" when you are safe.';
            this.isExecutingSOS = false;
        }, 3000);
    },

    // ============ WHATSAPP DEEP LINK ============
    openWhatsApp(phone, message) {
        const cleanPhone = phone.replace(/[^0-9+]/g, '').replace(/^\+/, '');
        const text = encodeURIComponent(message || '🚨 SOS! I need help! Please check on me.');
        window.open(`https://wa.me/${cleanPhone}?text=${text}`, '_blank');
    },

    // ============ ALARM ============
    playAlarm() {
        this.stopAlarm();
        try {
            // Generate alarm using Web Audio API (no external files needed)
            const audioCtx = new (window.AudioContext || window.webkitAudioContext)();
            const oscillator = audioCtx.createOscillator();
            const gainNode = audioCtx.createGain();
            oscillator.connect(gainNode);
            gainNode.connect(audioCtx.destination);
            oscillator.type = 'square';
            oscillator.frequency.value = 800;
            gainNode.gain.value = 0.3;

            // Alternate between two tones for alarm effect
            const now = audioCtx.currentTime;
            for (let i = 0; i < 20; i++) {
                oscillator.frequency.setValueAtTime(800, now + i * 0.5);
                oscillator.frequency.setValueAtTime(600, now + i * 0.5 + 0.25);
            }

            oscillator.start();
            oscillator.stop(now + 10);
            this.alarmAudio = { audioCtx, oscillator };
        } catch (e) { console.error('Alarm failed:', e); }
    },

    stopAlarm() {
        if (this.alarmAudio) {
            try {
                this.alarmAudio.oscillator.stop();
                this.alarmAudio.audioCtx.close();
            } catch { }
            this.alarmAudio = null;
        }
    },

    // ============ LOCATION HELPER ============
    getCurrentLocation() {
        return new Promise((resolve) => {
            if (!navigator.geolocation) { resolve(null); return; }
            navigator.geolocation.getCurrentPosition(
                (pos) => resolve({ lat: pos.coords.latitude, lng: pos.coords.longitude }),
                () => resolve(null),
                { enableHighAccuracy: true, timeout: 5000 }
            );
        });
    },

    // ============ VALIDATION POPUP ============
    showValidationErrorPopup() {
        const modal = document.createElement('div');
        modal.className = 'validation-popup';
        modal.style.cssText = `
            position: fixed; top: 0; left: 0; width: 100vw; height: 100vh;
            background: rgba(0,0,0,0.6); backdrop-filter: blur(4px);
            z-index: 9999; display: flex; align-items: center; justify-content: center;
        `;
        const content = document.createElement('div');
        content.style.cssText = `
            background: rgba(13, 17, 32, 0.95); padding: 24px; border-radius: 16px;
            border: 1px solid rgba(239,68,68,0.4); box-shadow: 0 10px 30px rgba(239,68,68,0.2);
            text-align: center; max-width: 320px; font-family: 'Inter', sans-serif; color: white;
        `;
        content.innerHTML = `
            <div style="font-size: 32px; margin-bottom: 12px;">⚠️</div>
            <h3 style="font-family: 'Outfit'; font-size: 18px; font-weight: 700; margin-bottom: 8px;">Missing Fields</h3>
            <p style="font-size: 13px; color: #94a3b8; margin-bottom: 20px;">
                Name is required, and you must provide either a Phone number or an Email address.
            </p>
            <button id="btnValidationClose" style="
                background: linear-gradient(135deg, #8b5cf6 0%, #d946ef 100%);
                color: white; border: none; font-weight: 700; font-family: 'Outfit';
                padding: 10px; width: 100%; border-radius: 12px; cursor: pointer;
            ">Got it</button>
        `;
        modal.appendChild(content);
        document.body.appendChild(modal);

        document.getElementById('btnValidationClose').onclick = () => {
            modal.remove();
            this.highlightMissingFields();
        };
    },

    highlightMissingFields() {
        const nameEl = document.getElementById('contactName');
        const phoneEl = document.getElementById('contactPhone');
        const emailEl = document.getElementById('contactEmail');
        
        const applyHighlight = (el) => {
            el.style.border = '1px solid #ef4444';
            el.style.boxShadow = '0 0 12px rgba(239,68,68,0.4)';
            el.style.transition = 'all 0.3s ease';
            el.addEventListener('input', function removeHighlight() {
                el.style.border = '1px solid rgba(255,255,255,0.1)';
                el.style.boxShadow = 'none';
                el.removeEventListener('input', removeHighlight);
            });
        };

        if (!nameEl.value.trim()) applyHighlight(nameEl);
        if (!phoneEl.value.trim() && !emailEl.value.trim()) {
            applyHighlight(phoneEl);
            applyHighlight(emailEl);
        }
    }
};

// Initialize when DOM is ready
document.addEventListener('DOMContentLoaded', () => SOS.init());
