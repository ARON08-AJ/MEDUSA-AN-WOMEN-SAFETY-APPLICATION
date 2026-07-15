/* ============================================
   WOMEN SAFETY EPS - Web Application
   Autocomplete, Routing, AI Safety Analysis
   ============================================ */

// ============ CONFIG ============
const CONFIG = {
    ORS_BASE_URL: '/ors',
    API_BASE: '/api',
    DEFAULT_CENTER: [12.9716, 77.5946], // Bengaluru
    DEFAULT_ZOOM: 13,
    SEGMENT_CHUNK_SIZE: 10,
    AUTOCOMPLETE_DELAY: 350, // ms debounce
    PARALLEL_BATCH_SIZE: 10,  // Process 3 segments concurrently
};

// ============ STATE ============
const state = {
    map: null,
    routeLayer: null,
    segmentLayers: [],
    segmentMarkers: [],
    markers: [],
    originLatLng: null,
    destinationLatLng: null,
    originName: '',
    destinationName: '',
    routeCoordinates: [],
    segments: [],
    analysisResults: null,
    journeyActive: false,
    currentSegmentIndex: 0,
    autocompleteTimers: {},
    activeDropdown: null,
    // GPS & Journey
    gpsWatchId: null,
    liveMarker: null,
    lastGpsPosition: null,
    lastGpsTime: null,
    confirmedCheckpoints: new Set(),
    gpsLostTimer: null,
    // Journey telemetry (used by SOS email)
    journeyStartTime: null,     // ISO string set when journey starts
    offlineSince: null,          // ISO string set when GPS signal lost
    tripDistanceKm: 0,           // cumulative km travelled
    avgPaceMinKm: null,          // avg min/km from GPS positions
    _paceReadings: [],           // internal array for rolling average
};

window.EPSState = state;

// ============ INIT ============
function bootAppRuntime() {
    if (window.__EPS_APP_BOOTED__) return;
    window.__EPS_APP_BOOTED__ = true;
    initMap();
    initAutocomplete();
    bindEvents();
    checkOnlineStatus();
    // Register Service Worker for offline support
    if ('serviceWorker' in navigator) {
        navigator.serviceWorker.register('/sw.js').then(() => {
            console.log('📦 Service Worker registered');
        }).catch(err => console.warn('SW registration failed:', err));
    }
}

window.EPSBootApp = bootAppRuntime;

if (!window.__EPS_REACT_SHELL__) {
    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', bootAppRuntime);
    } else {
        bootAppRuntime();
    }
}

function initMap() {
    state.map = L.map('map', {
        zoomControl: false,
        attributionControl: true,
    }).setView(CONFIG.DEFAULT_CENTER, CONFIG.DEFAULT_ZOOM);

    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
        attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>',
        maxZoom: 19,
    }).addTo(state.map);

    state.map.on('click', (e) => handleMapClick(e.latlng));
}

// ============ AUTOCOMPLETE ============
function initAutocomplete() {
    const originInput = document.getElementById('originInput');
    const destInput = document.getElementById('destinationInput');

    setupAutocompleteInput(originInput, 'originDropdown', 'origin');
    setupAutocompleteInput(destInput, 'destinationDropdown', 'destination');

    // Clear buttons
    document.getElementById('originClear').addEventListener('click', () => {
        originInput.value = '';
        state.originLatLng = null;
        state.originName = '';
        clearMarkerByType('origin');
        document.getElementById('originClear').classList.add('hidden');
        document.getElementById('originDropdown').classList.add('hidden');
    });
    document.getElementById('destClear').addEventListener('click', () => {
        destInput.value = '';
        state.destinationLatLng = null;
        state.destinationName = '';
        clearMarkerByType('destination');
        document.getElementById('destClear').classList.add('hidden');
        document.getElementById('destinationDropdown').classList.add('hidden');
    });

    // Close dropdowns when clicking outside
    document.addEventListener('click', (e) => {
        if (!e.target.closest('.input-wrapper')) {
            document.getElementById('originDropdown').classList.add('hidden');
            document.getElementById('destinationDropdown').classList.add('hidden');
        }
    });
}

function setupAutocompleteInput(input, dropdownId, type) {
    input.addEventListener('input', (e) => {
        const query = e.target.value.trim();
        const clearBtn = type === 'origin' ? 'originClear' : 'destClear';

        if (query.length > 0) {
            document.getElementById(clearBtn).classList.remove('hidden');
        } else {
            document.getElementById(clearBtn).classList.add('hidden');
            document.getElementById(dropdownId).classList.add('hidden');
            return;
        }

        if (query.length < 2) return;

        // Debounce
        clearTimeout(state.autocompleteTimers[type]);
        state.autocompleteTimers[type] = setTimeout(async () => {
            const results = await geocodeSearch(query);
            renderDropdown(dropdownId, results, type);
        }, CONFIG.AUTOCOMPLETE_DELAY);
    });

    input.addEventListener('focus', () => {
        const query = input.value.trim();
        if (query.length >= 2) {
            const dropdown = document.getElementById(dropdownId);
            if (dropdown.children.length > 0) {
                dropdown.classList.remove('hidden');
            }
        }
    });

    input.addEventListener('keydown', (e) => {
        const dropdown = document.getElementById(dropdownId);
        if (e.key === 'Escape') {
            dropdown.classList.add('hidden');
        }
        if (e.key === 'Enter') {
            e.preventDefault();
            const activeItem = dropdown.querySelector('.autocomplete-item.active');
            if (activeItem) {
                activeItem.click();
            } else if (dropdown.children.length > 0 && !dropdown.classList.contains('hidden')) {
                dropdown.children[0].click();
            }
        }
        if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
            e.preventDefault();
            navigateDropdown(dropdownId, e.key === 'ArrowDown' ? 1 : -1);
        }
    });
}

async function geocodeSearch(query) {
    try {
        // Use our proxy to avoid CORS issues with the Nominatim User-Agent requirement
        const res = await fetch(`${CONFIG.API_BASE}/geocode?q=${encodeURIComponent(query)}`);
        if (!res.ok) return [];
        return await res.json();
    } catch {
        return [];
    }
}

function renderDropdown(dropdownId, results, type) {
    const dropdown = document.getElementById(dropdownId);
    dropdown.innerHTML = '';

    if (results.length === 0) {
        dropdown.innerHTML = '<div class="autocomplete-empty">No results found</div>';
        dropdown.classList.remove('hidden');
        return;
    }

    results.forEach((r, idx) => {
        const item = document.createElement('div');
        item.className = 'autocomplete-item';
        item.innerHTML = `
            <span class="ac-icon">📍</span>
            <div class="ac-text">
                <div class="ac-name">${escapeHtml(r.name)}</div>
                ${r.region ? `<div class="ac-region">${escapeHtml(r.region)}</div>` : ''}
            </div>
        `;
        item.addEventListener('click', () => selectAutocompleteItem(type, r, dropdownId));
        if (idx === 0) item.classList.add('active');
        dropdown.appendChild(item);
    });

    dropdown.classList.remove('hidden');
}

function navigateDropdown(dropdownId, direction) {
    const dropdown = document.getElementById(dropdownId);
    const items = dropdown.querySelectorAll('.autocomplete-item');
    if (items.length === 0) return;

    let activeIdx = -1;
    items.forEach((item, i) => {
        if (item.classList.contains('active')) activeIdx = i;
    });

    items.forEach(item => item.classList.remove('active'));
    let newIdx = activeIdx + direction;
    if (newIdx < 0) newIdx = items.length - 1;
    if (newIdx >= items.length) newIdx = 0;
    items[newIdx].classList.add('active');
    items[newIdx].scrollIntoView({ block: 'nearest' });
}

function selectAutocompleteItem(type, result, dropdownId) {
    const latlng = L.latLng(result.lat, result.lng);
    const inputId = type === 'origin' ? 'originInput' : 'destinationInput';

    document.getElementById(inputId).value = result.name;
    document.getElementById(dropdownId).classList.add('hidden');

    // Clear previous marker of same type
    clearMarkerByType(type);

    if (type === 'origin') {
        state.originLatLng = latlng;
        state.originName = result.name;
        addMarker(latlng, 'origin', `📍 ${result.name}`);
    } else {
        state.destinationLatLng = latlng;
        state.destinationName = result.name;
        addMarker(latlng, 'destination', `🏁 ${result.name}`);
    }

    // Fly to location
    state.map.flyTo(latlng, 15, { duration: 1.2 });
}

function clearMarkerByType(type) {
    state.markers = state.markers.filter(m => {
        if (m._type === type) {
            state.map.removeLayer(m);
            return false;
        }
        return true;
    });
}

// ============ EVENTS ============
function bindEvents() {
    document.getElementById('btnGetRoute').addEventListener('click', handleGetRoute);
    document.getElementById('btnAnalyze').addEventListener('click', handleAnalyzeRoute);
    document.getElementById('btnStartJourney').addEventListener('click', handleStartJourney);
    document.getElementById('btnStopJourney').addEventListener('click', handleStopJourney);
    document.getElementById('btnClearRoute').addEventListener('click', handleClearRoute);
    document.getElementById('btnZoomIn').addEventListener('click', () => state.map?.zoomIn());
    document.getElementById('btnZoomOut').addEventListener('click', () => state.map?.zoomOut());
    document.getElementById('btnCloseResults').addEventListener('click', () => {
        document.getElementById('resultsPanel').classList.add('hidden');
    });
    document.getElementById('btnDismissAlert').addEventListener('click', () => {
        document.getElementById('alertToast').classList.add('hidden');
    });

    // Use My Location button
    document.getElementById('btnMyLocation')?.addEventListener('click', handleUseMyLocation);

    // SOS button
    document.getElementById('btnSOS')?.addEventListener('click', () => {
        if (typeof SOS !== 'undefined') SOS.showSOSOverlay('manual');
    });

    window.addEventListener('online', () => updateConnectionStatus(true));
    window.addEventListener('offline', () => updateConnectionStatus(false));
}

function checkOnlineStatus() {
    updateConnectionStatus(navigator.onLine);
}

function updateConnectionStatus(online) {
    const badge = document.getElementById('connectionStatus');
    const text = badge.querySelector('.status-text');
    badge.className = online ? 'status-badge online' : 'status-badge offline';
    text.textContent = online ? 'Online' : 'Offline';
    // Update journey panel too
    const jStatus = document.getElementById('jOnlineStatus');
    if (jStatus) jStatus.textContent = online ? '📶 Online' : '📵 Offline';
}

// ============ USE MY LOCATION ============
function handleUseMyLocation() {
    const btn = document.getElementById('btnMyLocation');
    if (!navigator.geolocation) {
        showAlert('error', '❌ GPS Not Available', 'Your browser does not support geolocation.');
        return;
    }
    btn.textContent = '⏳';
    navigator.geolocation.getCurrentPosition(
        async (pos) => {
            const lat = pos.coords.latitude;
            const lng = pos.coords.longitude;
            state.originLatLng = { lat, lng };
            // Reverse geocode to get place name
            try {
                const res = await fetch(`${CONFIG.API_BASE}/reverse-geocode?lat=${lat}&lng=${lng}`);
                if (res.ok) {
                    const geo = await res.json();
                    const name = [geo.road, geo.suburb, geo.city].filter(Boolean).join(', ') || `${lat.toFixed(4)}, ${lng.toFixed(4)}`;
                    state.originName = name;
                    document.getElementById('originInput').value = name;
                    document.getElementById('originClear').classList.remove('hidden');
                }
            } catch {
                document.getElementById('originInput').value = `${lat.toFixed(4)}, ${lng.toFixed(4)}`;
            }
            addMarker(state.originLatLng, 'origin', 'A');
            state.map.setView([lat, lng], 14);
            btn.textContent = '📍';
            showAlert('success', '📍 Location Found', 'Your current location has been set as the starting point.');
        },
        (err) => {
            btn.textContent = '📍';
            showAlert('error', '❌ Location Error', err.message || 'Could not get your location. Check GPS permissions.');
        },
        { enableHighAccuracy: true, timeout: 10000, maximumAge: 0 }
    );
}

// ============ MAP INTERACTIONS ============
function handleMapClick(latlng) {
    if (!state.originLatLng) {
        state.originLatLng = latlng;
        state.originName = `${latlng.lat.toFixed(5)}, ${latlng.lng.toFixed(5)}`;
        document.getElementById('originInput').value = state.originName;
        document.getElementById('originClear').classList.remove('hidden');
        addMarker(latlng, 'origin', '📍 Start');
        // Reverse geocode for better place name
        fetch(`${CONFIG.API_BASE}/reverse-geocode?lat=${latlng.lat}&lng=${latlng.lng}`)
            .then(r => r.ok ? r.json() : null).then(geo => {
                if (!geo) return;
                const name = [geo.road, geo.suburb, geo.city].filter(Boolean).join(', ');
                if (name) {
                    state.originName = name;
                    document.getElementById('originInput').value = name;
                }
            }).catch(() => {});
    } else if (!state.destinationLatLng) {
        state.destinationLatLng = latlng;
        state.destinationName = `${latlng.lat.toFixed(5)}, ${latlng.lng.toFixed(5)}`;
        document.getElementById('destinationInput').value = state.destinationName;
        document.getElementById('destClear').classList.remove('hidden');
        addMarker(latlng, 'destination', '🏁 End');
        // Reverse geocode for better place name
        fetch(`${CONFIG.API_BASE}/reverse-geocode?lat=${latlng.lat}&lng=${latlng.lng}`)
            .then(r => r.ok ? r.json() : null).then(geo => {
                if (!geo) return;
                const name = [geo.road, geo.suburb, geo.city].filter(Boolean).join(', ');
                if (name) {
                    state.destinationName = name;
                    document.getElementById('destinationInput').value = name;
                }
            }).catch(() => {});
    }
}

function addMarker(latlng, type, label) {
    const color = type === 'origin' ? '#10b981' : '#ef4444';
    const icon = L.divIcon({
        className: 'custom-marker',
        html: `<div style="
            width: 32px; height: 32px;
            background: ${color};
            border-radius: 50% 50% 50% 0;
            transform: rotate(-45deg);
            display: flex; align-items: center; justify-content: center;
            box-shadow: 0 4px 15px ${color}66;
            border: 3px solid white;
        "><span style="transform: rotate(45deg); font-size: 12px; color: white; font-weight: bold;">${type === 'origin' ? 'A' : 'B'}</span></div>`,
        iconSize: [32, 32],
        iconAnchor: [16, 32],
    });

    const marker = L.marker(latlng, { icon }).addTo(state.map);
    marker._type = type;
    marker.bindPopup(`<b>${label}</b><br>${latlng.lat.toFixed(5)}, ${latlng.lng.toFixed(5)}`);
    state.markers.push(marker);
}

// ============ ROUTING ============
async function handleGetRoute() {
    // If origin/dest not set from autocomplete, try geocoding input text
    if (!state.originLatLng) {
        const originText = document.getElementById('originInput').value.trim();
        if (originText) {
            const coords = parseCoords(originText);
            if (coords) {
                state.originLatLng = L.latLng(coords.lat, coords.lng);
                state.originName = originText;
                addMarker(state.originLatLng, 'origin', '📍 Start');
            } else {
                const results = await geocodeSearch(originText);
                if (results.length > 0) {
                    selectAutocompleteItem('origin', results[0], 'originDropdown');
                }
            }
        }
    }

    if (!state.destinationLatLng) {
        const destText = document.getElementById('destinationInput').value.trim();
        if (destText) {
            const coords = parseCoords(destText);
            if (coords) {
                state.destinationLatLng = L.latLng(coords.lat, coords.lng);
                state.destinationName = destText;
                addMarker(state.destinationLatLng, 'destination', '🏁 End');
            } else {
                const results = await geocodeSearch(destText);
                if (results.length > 0) {
                    selectAutocompleteItem('destination', results[0], 'destinationDropdown');
                }
            }
        }
    }

    if (!state.originLatLng || !state.destinationLatLng) {
        showAlert('warning', '⚠️ Missing Locations', 'Type a place name or click on the map to set start and end points.');
        return;
    }

    try {
        showAlert('info', '🗺️ Finding Routes', 'Calculating routes including alternatives...');
        const routes = await fetchRoutes(state.originLatLng, state.destinationLatLng);

        if (routes.length === 1) {
            // Only one route found — use it directly
            displayRoute(routes[0]);
            hideAlert();
        } else {
            // Multiple routes — show all on map and let user choose
            displayMultipleRoutes(routes);
            hideAlert();
        }
    } catch (err) {
        showAlert('error', '❌ Route Error', err.message || 'Failed to find route.');
    }
}

function parseCoords(text) {
    if (!text) return null;
    const parts = text.split(',').map(s => parseFloat(s.trim()));
    if (parts.length === 2 && !isNaN(parts[0]) && !isNaN(parts[1])) {
        return { lat: parts[0], lng: parts[1] };
    }
    return null;
}

async function fetchRoutes(origin, destination) {
    // OSRM supports alternatives — request up to 3 routes
    const url = `https://router.project-osrm.org/route/v1/driving/${origin.lng},${origin.lat};${destination.lng},${destination.lat}?overview=full&geometries=geojson&steps=true&alternatives=3`;
    const res = await fetch(url);

    if (!res.ok) {
        const errText = await res.text().catch(() => '');
        throw new Error(`Route service error ${res.status}: ${errText}`);
    }

    const data = await res.json();
    if (!data.routes || data.routes.length === 0) {
        throw new Error('No route found between these locations');
    }

    return data.routes.map((route, idx) => ({
        coordinates: route.geometry.coordinates.map(c => [c[1], c[0]]),
        distance: route.distance || 0,
        duration: route.duration || 0,
        routeIndex: idx,
    }));
}

const ROUTE_COLORS = ['#8b5cf6', '#06b6d4', '#f59e0b']; // purple, teal, orange
const ROUTE_LABELS = ['Route A (Primary)', 'Route B (Alternative)', 'Route C (Alternative)'];

function displayMultipleRoutes(routes) {
    clearRouteDisplay();
    state.allRoutes = routes;
    state.altRouteLayers = [];

    // Draw all routes on the map
    routes.forEach((route, idx) => {
        const layer = L.polyline(route.coordinates, {
            color: ROUTE_COLORS[idx] || '#999',
            weight: idx === 0 ? 5 : 4,
            opacity: idx === 0 ? 0.85 : 0.45,
            dashArray: idx === 0 ? null : '10, 8',
            smoothFactor: 1.2,
        }).addTo(state.map);
        layer.bindTooltip(`${ROUTE_LABELS[idx]} — ${formatDistance(route.distance)}`, { sticky: true });
        state.altRouteLayers.push(layer);
    });

    const allCoords = routes.flatMap(r => r.coordinates);
    state.map.fitBounds(L.latLngBounds(allCoords), { padding: [60, 60] });

    // Show bottom HUD with stats for primary route
    document.getElementById('routeDistance').textContent = formatDistance(routes[0].distance);
    document.getElementById('routeDuration').textContent = formatDuration(routes[0].duration);
    document.getElementById('routeSegments').textContent = '—';
    document.getElementById('controlPanel').classList.remove('hidden');

    // Show route picker as a floating popup panel
    showRoutePicker(routes);
}

function showRoutePicker(routes) {
    // Remove old picker if any
    let existing = document.getElementById('routePickerPopup');
    if (existing) existing.remove();

    const popup = document.createElement('div');
    popup.id = 'routePickerPopup';
    popup.style.cssText = `
        position: fixed; top: 50%; left: 50%; transform: translate(-50%, -50%);
        z-index: 2000; background: rgba(13,17,32,0.96); border: 1px solid rgba(255,255,255,0.1);
        border-radius: 20px; padding: 24px; min-width: 320px; max-width: 380px;
        box-shadow: 0 20px 60px rgba(0,0,0,0.7); backdrop-filter: blur(20px);
    `;

    popup.innerHTML = `
        <div style="font-family:'Outfit',sans-serif; font-size:17px; font-weight:700; margin-bottom:16px; display:flex; justify-content:space-between; align-items:center;">
            🛤️ Choose Your Route
            <button onclick="document.getElementById('routePickerPopup').remove()" style="background:none;border:none;color:#94a3b8;cursor:pointer;font-size:18px;">✕</button>
        </div>
        <p style="font-size:12px; color:#64748b; margin-bottom:16px;">Select a route to analyze its safety.</p>
        ${routes.map((route, idx) => `
            <div onclick="selectRoute(${idx}); document.getElementById('routePickerPopup').remove();"
                 style="border-left: 4px solid ${ROUTE_COLORS[idx]}; padding: 12px 14px; margin-bottom: 10px;
                        cursor: pointer; border-radius: 10px; background: rgba(255,255,255,0.04);
                        transition: all 0.2s; font-family:'Inter',sans-serif;"
                 onmouseover="this.style.background='rgba(139,92,246,0.15)'"
                 onmouseout="this.style.background='rgba(255,255,255,0.04)'">
                <div style="font-weight:700; font-size:14px; margin-bottom:4px;">${ROUTE_LABELS[idx]}</div>
                <div style="font-size:12px; color:#94a3b8;">📏 ${formatDistance(route.distance)} &nbsp;·&nbsp; ⏱️ ${formatDuration(route.duration)}</div>
            </div>
        `).join('')}
    `;
    document.body.appendChild(popup);
}

function selectRoute(idx) {
    const route = state.allRoutes[idx];

    // Clear alt route layers
    if (state.altRouteLayers) {
        state.altRouteLayers.forEach(l => state.map.removeLayer(l));
        state.altRouteLayers = [];
    }

    // Display the selected route normally
    displayRoute(route);
}

function displayRoute(route) {
    clearRouteDisplay();
    state.routeCoordinates = route.coordinates;

    state.routeLayer = L.polyline(route.coordinates, {
        color: '#8b5cf6',
        weight: 5,
        opacity: 0.85,
        smoothFactor: 1,
    }).addTo(state.map);

    state.map.fitBounds(state.routeLayer.getBounds(), { padding: [60, 60] });
    createSegments(route.coordinates);

    document.getElementById('routeDistance').textContent = formatDistance(route.distance);
    document.getElementById('routeDuration').textContent = formatDuration(route.duration);
    document.getElementById('routeSegments').textContent = state.segments.length;
    document.getElementById('controlPanel').classList.remove('hidden');
}

function createSegments(coordinates) {
    state.segments = [];

    // Calculate total route distance using haversine
    let totalDistKm = 0;
    for (let i = 1; i < coordinates.length; i++) {
        totalDistKm += haversineKm(coordinates[i - 1], coordinates[i]);
    }

    // Smart segment sizing: ~3km per segment, min 5 segments, max 30
    const TARGET_KM_PER_SEGMENT = 3;
    let targetSegments = Math.round(totalDistKm / TARGET_KM_PER_SEGMENT);
    targetSegments = Math.max(5, Math.min(30, targetSegments));

    // Calculate how many GPS points per segment
    const pointsPerSegment = Math.max(2, Math.floor(coordinates.length / targetSegments));

    for (let i = 0; i < coordinates.length - 1; i += pointsPerSegment) {
        const startIdx = i;
        const endIdx = Math.min(i + pointsPerSegment, coordinates.length - 1);
        const segCoords = coordinates.slice(startIdx, endIdx + 1);

        // Calculate this segment's actual distance
        let segDistKm = 0;
        for (let j = 1; j < segCoords.length; j++) {
            segDistKm += haversineKm(segCoords[j - 1], segCoords[j]);
        }

        state.segments.push({
            segment_id: generateId(),
            road_name: `${state.originName || 'A'} → ${state.destinationName || 'B'} (Seg ${state.segments.length + 1})`,
            start_lat: coordinates[startIdx][0],
            start_lng: coordinates[startIdx][1],
            end_lat: coordinates[endIdx][0],
            end_lng: coordinates[endIdx][1],
            segment_order: state.segments.length,
            coordinates: segCoords,
            distance_km: Math.round(segDistKm * 10) / 10,
        });
    }

    console.log(`📏 Route: ${totalDistKm.toFixed(1)}km → ${state.segments.length} segments (~${(totalDistKm / state.segments.length).toFixed(1)}km each)`);
}

/** Haversine formula — distance between two [lat,lng] points in km */
function haversineKm(a, b) {
    const R = 6371;
    const dLat = (b[0] - a[0]) * Math.PI / 180;
    const dLng = (b[1] - a[1]) * Math.PI / 180;
    const sinLat = Math.sin(dLat / 2);
    const sinLng = Math.sin(dLng / 2);
    const h = sinLat * sinLat + Math.cos(a[0] * Math.PI / 180) * Math.cos(b[0] * Math.PI / 180) * sinLng * sinLng;
    return R * 2 * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h));
}

// ============ SAFETY ANALYSIS (Area-Clustered Pipeline) ============
// Instead of 1 AI call per segment (114 calls = slow), we:
//   Phase 1: Scan all segments (reverse geocode + POI) in hyper-parallel
//   Phase 2: Group segments by neighborhood/area
//   Phase 3: 1 AI call per AREA (~10-15 calls = fast) + heuristic for obvious ones

const _searchCache = new Map();

async function cachedSearch(query) {
    if (_searchCache.has(query)) return _searchCache.get(query);
    try {
        const res = await fetch(`${CONFIG.API_BASE}/search?q=${encodeURIComponent(query)}`);
        if (res.ok) {
            const data = await res.json();
            const results = data.results || [];
            _searchCache.set(query, results);
            return results;
        }
    } catch { }
    _searchCache.set(query, []);
    return [];
}

// scanSegment was removed because we now do bulk POI fetching in Phase 1

/** Phase 3 helper: Analyze one area — search + AI (or heuristic) */
async function analyzeArea(area, travelHour) {
    const { suburb, city, segments } = area;
    const isNight = travelHour >= 18 || travelHour < 6;

    // Aggregate POI data: use MAX across segments in this area
    let maxBars = 0, maxAlcohol = 0, maxPolice = 0, maxHospitals = 0;
    segments.forEach(s => {
        maxBars = Math.max(maxBars, s.poiData.bars_and_pubs || 0);
        maxAlcohol = Math.max(maxAlcohol, s.poiData.alcohol_shops || 0);
        maxPolice = Math.max(maxPolice, s.poiData.police_stations || 0);
        maxHospitals = Math.max(maxHospitals, s.poiData.hospitals || 0);
    });
    const totalRisk = maxBars + maxAlcohol;

    // Web search for this area (cached across areas with same query)
    let searchQuery;
    if (suburb && city) searchQuery = `${suburb} ${city} women safety crime news`;
    else if (city) searchQuery = `${city} women safety crime harassment news`;
    else searchQuery = 'India women safety crime news';

    const webData = await cachedSearch(searchQuery);

    // Check if news contains crime keywords
    const newsText = webData.map(w => `${w.title} ${w.snippet}`).join(' ').toLowerCase();
    const hasCrimeNews = /murder|rape|assault|harass|molest|kidnap|stab|attack|gang/.test(newsText);

    // HEURISTIC: Only for truly obvious safe cases. Everything else → AI.
    // At night: only areas WITH police AND no crime news get heuristic CAUTION.
    // At night: areas WITHOUT police → ALWAYS go to AI (these are the dangerous ones).
    // Any area with crime news → ALWAYS goes to AI regardless of time.
    if (totalRisk === 0 && !hasCrimeNews && !isNight && maxPolice > 0) {
        // DAYTIME + no bars + police nearby + no crime = obviously safe
        const areaName = suburb || city || 'This area';
        return {
            safety_status: 'SAFE', confidence: 0.85,
            summary: `${areaName} has no bars/liquor shops and police presence nearby.`,
            explanation: `No alcohol-related risk multipliers detected in ${areaName}. Police stations are nearby providing security coverage. No concerning crime reports found in recent news.`,
            keywords: ['safe area', 'police presence'], crime_types: [],
            sources: webData, sources_count: webData.length, _heuristic: true
        };
    }
    if (totalRisk === 0 && !hasCrimeNews && !isNight && maxPolice === 0) {
        // DAYTIME + no bars + no police + no crime = mild caution
        const areaName = suburb || city || 'This area';
        return {
            safety_status: 'CAUTION', confidence: 0.70,
            summary: `${areaName} has no bars but lacks emergency services nearby.`,
            explanation: `No alcohol-related risks in ${areaName}, but the area lacks police stations and hospitals. Keep emergency contacts ready.`,
            keywords: ['no emergency services'], crime_types: [],
            sources: webData, sources_count: webData.length, _heuristic: true
        };
    }
    // ALL NIGHT CASES and ALL CRIME CASES → go to AI for genuine reasoning

    // AI ANALYSIS: For areas with risk multipliers or crime news
    const areaName = [suburb, city].filter(Boolean).join(', ') || 'Unknown Area';
    try {
        const analyzeRes = await fetch(`${CONFIG.API_BASE}/analyze`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
                segment_id: `area_${suburb}_${city}`,
                road_name: areaName,
                web_data: webData,
                poi_data: { bars_and_pubs: maxBars, alcohol_shops: maxAlcohol, police_stations: maxPolice, hospitals: maxHospitals },
                travel_hour: travelHour
            }),
        });

        if (analyzeRes.ok) {
            const decision = await analyzeRes.json();
            decision.sources = webData;
            decision.sources_count = webData.length;
            return decision;
        }
    } catch (e) {
        console.warn(`AI analysis failed for area ${areaName}:`, e);
    }

    return {
        safety_status: 'UNKNOWN', confidence: 0, summary: 'Analysis unavailable',
        explanation: 'Could not reach AI service.', keywords: [], crime_types: [],
        sources: webData, sources_count: webData.length
    };
}

/** Light per-segment note — does NOT override AI judgment, just adds local context */
function adjustForLocalPOI(result) {
    // With the 70B model reasoning correctly, we don't override its judgment.
    // Just pass through — the AI already considers POI data.
    return result;
}

async function handleAnalyzeRoute() {
    // Check if we have actual route coordinates (not just segments)
    if (!state.routeCoordinates || state.routeCoordinates.length === 0) {
        showAlert('warning', '⚠️ No Route', 'Find a route first before analyzing.');
        return;
    }
    if (state.segments.length === 0) {
        showAlert('warning', '⚠️ No Segments', 'Route has no segments. Try finding the route again.');
        return;
    }

    const progressPanel = document.getElementById('analysisProgress');
    const progressBar = document.getElementById('progressBar');
    const progressText = document.getElementById('progressText');
    const progressDetails = document.getElementById('progressDetails');

    progressPanel.classList.remove('hidden');
    progressBar.style.width = '0%';
    _searchCache.clear();

    const total = state.segments.length;
    const allResults = new Array(total);
    const startTime = Date.now();
    const travelHour = new Date().getHours();
    const isNightTravel = travelHour >= 18 || travelHour < 6;
    const timeLabel = isNightTravel ? '🌙 Night' : '☀️ Day';

    try {
        // ═══════════════════════════════════════════════
        //  PHASE 1: Scan ALL segments (geo + POI) — hyper-parallel
        // ═══════════════════════════════════════════════
        progressText.textContent = `📡 Phase 1/3 — Fetching POI data for ${total} segments...`;

        // 1. Bulk POI Fetch (1 fast call instead of N calls)
        const allCoords = state.segments.map(s => {
            const mid = Math.floor(s.coordinates.length / 2);
            return [s.coordinates[mid][0], s.coordinates[mid][1]];
        });

        let bulkPoiData = [];
        try {
            const bulkPoiRes = await fetch(`${CONFIG.API_BASE}/places-bulk`, {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ coords: allCoords })
            });
            if (bulkPoiRes.ok) bulkPoiData = await bulkPoiRes.json();
        } catch (e) { console.error('Bulk POI fetch failed:', e); }

        // 2. Reverse Geocode in parallel (BigDataCloud handles this flawlessly)
        progressText.textContent = `📡 Phase 1/3 — Reverse geocoding ${total} segments (${timeLabel} mode)...`;
        const scanData = new Array(total);
        const scanBatch = 30; // Max batch size

        for (let i = 0; i < total; i += scanBatch) {
            const end = Math.min(i + scanBatch, total);
            const batch = [];
            for (let j = i; j < end; j++) {
                const lat = allCoords[j][0];
                const lng = allCoords[j][1];
                batch.push(
                    fetch(`${CONFIG.API_BASE}/reverse-geocode?lat=${lat}&lng=${lng}`)
                        .then(res => res.ok ? res.json() : {})
                        .catch(() => ({}))
                        .then(geo => ({
                            road: geo.road || '',
                            suburb: geo.suburb || '',
                            city: geo.city || '',
                            poiData: bulkPoiData[j] || { bars_and_pubs: 0, alcohol_shops: 0, police_stations: 0, hospitals: 0 },
                            lat, lng
                        }))
                );
            }
            const results = await Promise.all(batch);
            results.forEach((r, idx) => { scanData[i + idx] = r; });
            const pct = (Math.min(i + scanBatch, total) / total) * 30;
            progressBar.style.width = `${pct}%`;
            progressDetails.textContent = `📍 ${Math.min(i + scanBatch, total)}/${total} segments scanned`;
        }

        // Build smart, unique segment names using road-first + cumulative km distance
        let cumulativeKm = 0;
        scanData.forEach((sd, idx) => {
            // Calculate cumulative distance up to this segment's midpoint
            if (idx > 0) {
                cumulativeKm += state.segments[idx - 1].distance_km || 0;
            }
            const kmLabel = cumulativeKm < 1
                ? `${Math.round(cumulativeKm * 1000)}m`
                : `${cumulativeKm.toFixed(1)}km`;

            // Build name: road is most specific, then suburb, then city
            let name;
            if (sd.road) {
                // Show road + suburb context (e.g. "Hosur Road, Koramangala")
                const context = sd.suburb || sd.city || '';
                name = context ? `${sd.road}, ${context}` : sd.road;
            } else if (sd.suburb) {
                name = sd.city ? `${sd.suburb}, ${sd.city}` : sd.suburb;
            } else if (sd.city) {
                name = sd.city;
            } else {
                name = `Checkpoint ${idx + 1}`;
            }

            // Append km marker so segments on the same road are distinguishable
            state.segments[idx].location_name = `${name} · ${kmLabel}`;
        });

        // ═══════════════════════════════════════════════
        //  PHASE 2: Group segments into areas by road+suburb+city
        // ═══════════════════════════════════════════════
        const areaMap = {};
        scanData.forEach((sd, idx) => {
            // More granular: road+suburb+city (different roads in same suburb = separate areas)
            const key = `${sd.road || 'unknown'}|${sd.suburb || 'unknown'}|${sd.city || 'unknown'}`;
            if (!areaMap[key]) {
                areaMap[key] = { road: sd.road, suburb: sd.suburb, city: sd.city, segments: [] };
            }
            areaMap[key].segments.push({ index: idx, ...sd });
        });

        const areas = Object.values(areaMap);
        const heuristicAreas = [];
        const aiAreas = [];

        // Pre-classify: which areas need AI, which can be heuristic
        for (const area of areas) {
            let maxRisk = 0;
            area.segments.forEach(s => {
                maxRisk = Math.max(maxRisk, (s.poiData.bars_and_pubs || 0) + (s.poiData.alcohol_shops || 0));
            });
            if (maxRisk === 0) heuristicAreas.push(area);
            else aiAreas.push(area);
        }

        progressText.textContent = `🧠 Phase 2/3 — ${total} segments → ${areas.length} areas (${heuristicAreas.length} instant, ${aiAreas.length} need AI)`;
        progressBar.style.width = '35%';

        // ═══════════════════════════════════════════════
        //  PHASE 3: Analyze areas (heuristic + AI)
        // ═══════════════════════════════════════════════

        // 3a: Heuristic areas — instant, no AI call
        let areasComplete = 0;
        const totalAreas = areas.length;

        for (const area of heuristicAreas) {
            const result = await analyzeArea(area, travelHour);
            area.segments.forEach(seg => {
                allResults[seg.index] = adjustForLocalPOI({
                    ...result,
                    segment_id: state.segments[seg.index].segment_id,
                    poi_data: seg.poiData
                });
            });
            areasComplete++;
            const pct = 35 + (areasComplete / totalAreas) * 65;
            progressBar.style.width = `${pct}%`;
            progressDetails.textContent = `⚡ ${areasComplete}/${totalAreas} areas done (${heuristicAreas.length} instant)`;
        }

        // 3b: AI areas — parallel batches of 5
        const aiBatch = 5;
        for (let i = 0; i < aiAreas.length; i += aiBatch) {
            const batch = aiAreas.slice(i, i + aiBatch);
            progressText.textContent = `🧠 Phase 3/3 — AI analyzing ${batch.map(a => a.suburb || a.city || '?').join(', ')}...`;

            const areaResults = await Promise.all(batch.map(area => analyzeArea(area, travelHour)));

            areaResults.forEach((result, aIdx) => {
                batch[aIdx].segments.forEach(seg => {
                    allResults[seg.index] = adjustForLocalPOI({
                        ...result,
                        segment_id: state.segments[seg.index].segment_id,
                        poi_data: seg.poiData
                    });
                });
            });

            areasComplete += batch.length;
            const pct = 35 + (areasComplete / totalAreas) * 65;
            progressBar.style.width = `${pct}%`;
            const elapsed = ((Date.now() - startTime) / 1000).toFixed(0);
            progressDetails.textContent = `✅ ${areasComplete}/${totalAreas} areas done · ${elapsed}s elapsed`;
        }

        // ═══════════════════════════════════════════════
        //  DONE — display results
        // ═══════════════════════════════════════════════
        const totalTime = ((Date.now() - startTime) / 1000).toFixed(1);
        const analysisData = {
            route_id: generateId(),
            segment_results: allResults,
            processed_at: Date.now(),
        };

        state.analysisResults = analysisData;
        progressBar.style.width = '100%';
        progressText.textContent = '✅ Analysis complete!';
        progressDetails.textContent = `${total} segments · ${areas.length} areas · ${aiAreas.length} AI calls · ${totalTime}s total`;

        setTimeout(() => {
            progressPanel.classList.add('hidden');
            displayResults(analysisData);
            colorizeRoute(analysisData.segment_results);
            document.getElementById('btnStartJourney').classList.remove('hidden');
        }, 800);

    } catch (err) {
        progressPanel.classList.add('hidden');
        showAlert('error', '❌ Analysis Failed', err.message);
    }
}

function displayResults(data) {
    const panel = document.getElementById('resultsPanel');
    const overallDiv = document.getElementById('overallSafety');
    const segmentListDiv = document.getElementById('segmentList');

    const results = data.segment_results;
    let unsafeCount = 0, cautionCount = 0, safeCount = 0, totalConfidence = 0;

    results.forEach(r => {
        totalConfidence += (r.confidence || 0);
        switch ((r.safety_status || '').toUpperCase()) {
            case 'UNSAFE': unsafeCount++; break;
            case 'CAUTION': cautionCount++; break;
            case 'SAFE': safeCount++; break;
        }
    });

    const avgConfidence = results.length > 0 ? (totalConfidence / results.length) : 0;
    let overallStatus, overallClass, overallIcon;

    if (unsafeCount > 0) { overallStatus = 'UNSAFE'; overallClass = 'unsafe'; overallIcon = '🔴'; }
    else if (cautionCount > 0) { overallStatus = 'CAUTION'; overallClass = 'caution'; overallIcon = '🟡'; }
    else { overallStatus = 'SAFE'; overallClass = 'safe'; overallIcon = '🟢'; }

    overallDiv.className = `overall-safety ${overallClass}`;
    overallDiv.innerHTML = `
        <div class="overall-status">${overallIcon} ${overallStatus}</div>
        <div class="overall-confidence">
            Confidence: ${(avgConfidence * 100).toFixed(0)}% ·
            ${safeCount} safe, ${cautionCount} caution, ${unsafeCount} unsafe segments
        </div>
    `;

    segmentListDiv.innerHTML = '';
    results.forEach((r, idx) => {
        const status = (r.safety_status || 'UNKNOWN').toUpperCase();
        const statusClass = status.toLowerCase();
        const card = document.createElement('div');
        card.className = 'segment-card';

        const pd = r.poi_data || { bars_and_pubs: 0, alcohol_shops: 0, police_stations: 0, hospitals: 0 };
        const totalRisks = pd.bars_and_pubs + pd.alcohol_shops;
        const totalSafety = pd.police_stations + pd.hospitals;
        const sources = r.sources || [];
        const sourcesId = `sources-${idx}`;

        // Build sources HTML — show actual referenced websites like Google AI mode
        let sourcesHtml = '';
        if (sources.length > 0) {
            sourcesHtml = `
                <div class="sources-toggle" onclick="document.getElementById('${sourcesId}').classList.toggle('hidden'); this.querySelector('.toggle-arrow').classList.toggle('rotated')">
                    <span class="toggle-arrow">▶</span>
                    <span>📚 ${sources.length} Sources Referenced — Click to view</span>
                </div>
                <div id="${sourcesId}" class="sources-panel hidden">
                    ${sources.map((s, si) => `
                        <div class="source-item">
                            <div class="source-header">
                                <span class="source-index">${si + 1}</span>
                                <a href="${escapeHtml(s.url || '#')}" target="_blank" rel="noopener" class="source-title">${escapeHtml(s.title || 'Untitled')}</a>
                            </div>
                            <div class="source-snippet">${escapeHtml(s.snippet || '')}</div>
                            <div class="source-footer">
                                <span class="source-badge ${(s.source || '').toLowerCase().replace(/\s+/g, '-')}">${escapeHtml(s.source || 'Web')}</span>
                                <span class="source-url">${escapeHtml(s.url || '')}</span>
                            </div>
                        </div>
                    `).join('')}
                </div>
            `;
        }

        // Build POI detail breakdown
        let poiDetailHtml = '';
        if (totalRisks > 0 || totalSafety > 0) {
            poiDetailHtml = `
                <div class="poi-breakdown">
                    ${pd.bars_and_pubs > 0 ? `<span class="poi-tag risk">🍺 ${pd.bars_and_pubs} Bars/Pubs</span>` : ''}
                    ${pd.alcohol_shops > 0 ? `<span class="poi-tag risk">🍷 ${pd.alcohol_shops} Liquor Shops</span>` : ''}
                    ${pd.police_stations > 0 ? `<span class="poi-tag safe">🚔 ${pd.police_stations} Police</span>` : ''}
                    ${pd.hospitals > 0 ? `<span class="poi-tag safe">🏥 ${pd.hospitals} Hospitals</span>` : ''}
                </div>
            `;
        }

        card.innerHTML = `
            <div class="segment-card-header">
                <span class="segment-number">Seg ${idx + 1} — ${escapeHtml(state.segments[idx]?.location_name || 'Unknown')}</span>
                <span class="safety-badge ${statusClass}">${getStatusIcon(status)} ${status}</span>
            </div>
            <div class="segment-summary">${escapeHtml(r.explanation || r.summary || 'No details')}</div>
            <div class="segment-meta">
                <span>🍷 ${totalRisks} Risk</span>
                <span>🚓 ${totalSafety} Safe</span>
                <span>📊 ${((r.confidence || 0) * 100).toFixed(0)}%</span>
                <span>📚 ${sources.length} Refs</span>
            </div>
            ${poiDetailHtml}
            <div class="segment-keywords">
                ${(r.keywords || []).slice(0, 5).map(k => `<span class="keyword-tag">${escapeHtml(k)}</span>`).join('')}
            </div>
            ${sourcesHtml}
        `;
        card.addEventListener('click', (e) => {
            // Don't zoom if user clicks on a link or the sources toggle
            if (e.target.tagName === 'A' || e.target.closest('.sources-toggle') || e.target.closest('.sources-panel')) return;
            const seg = state.segments[idx];
            if (seg) {
                state.map.fitBounds(L.latLngBounds(
                    [seg.start_lat, seg.start_lng], [seg.end_lat, seg.end_lng]
                ), { padding: [50, 50], maxZoom: 16 });
            }
        });
        segmentListDiv.appendChild(card);
    });

    panel.classList.remove('hidden');
}

function colorizeRoute(results) {
    state.segmentLayers.forEach(l => state.map.removeLayer(l));
    state.segmentLayers = [];
    if (state.segmentMarkers) state.segmentMarkers.forEach(m => state.map.removeLayer(m));
    state.segmentMarkers = [];
    if (state.routeLayer) { state.map.removeLayer(state.routeLayer); state.routeLayer = null; }

    results.forEach((r, idx) => {
        const seg = state.segments[idx];
        if (!seg || !seg.coordinates) return;
        const status = (r.safety_status || 'UNKNOWN').toUpperCase();
        const color = getStatusColor(status);
        
        // Premium Polyline with glow
        const line = L.polyline(seg.coordinates, {
            color, weight: 6, opacity: 0.8, smoothFactor: 1.5,
            lineJoin: 'round', lineCap: 'round'
        }).addTo(state.map);

        const locName = seg.location_name || `Segment ${idx + 1}`;
        line.bindPopup(`
            <div style="font-family:'Outfit', sans-serif; padding: 4px;">
                <b style="font-size: 14px;">Seg ${idx + 1} — ${locName}</b><br>
                <span style="font-size: 12px; color: ${color}; font-weight: 700;">● ${status}</span><br>
                <p style="font-size: 11px; margin-top: 4px; color: #94a3b8;">${r.summary || ''}</p>
            </div>
        `);
        state.segmentLayers.push(line);

        // midIdx for marker
        const midIdx = Math.floor(seg.coordinates.length / 2);
        const midLat = seg.coordinates[midIdx][0];
        const midLng = seg.coordinates[midIdx][1];

        const iconColor = status === 'SAFE' ? '#10b981' : status === 'CAUTION' ? '#f59e0b' : status === 'UNSAFE' ? '#ef4444' : '#64748b';
        
        const marker = L.marker([midLat, midLng], {
            icon: L.divIcon({
                className: 'premium-marker',
                html: `
                    <div style="position: relative; display: flex; align-items: center; justify-content: center;">
                        <div style="background: ${iconColor}; width: 22px; height: 22px; border-radius: 50%; border: 3px solid white; box-shadow: 0 0 15px ${iconColor}; display: flex; align-items: center; justify-content: center; color: white; font-size: 10px; font-weight: 800; font-family: 'Outfit';">
                            ${idx + 1}
                        </div>
                    </div>
                `,
                iconSize: [22, 22],
                iconAnchor: [11, 11],
            })
        }).addTo(state.map);

        marker.bindPopup(`
            <div style="font-family:'Outfit',sans-serif; min-width:220px; padding: 12px; background: #0f172a; color: white; border-radius: 12px;">
                <div style="font-size:15px; font-weight:700; margin-bottom:6px; display: flex; justify-content: space-between;">
                    <span>Seg ${idx + 1}</span>
                    <span style="color: ${iconColor}">${status}</span>
                </div>
                <div style="font-size:12px; color: #94a3b8; line-height:1.5; margin-bottom: 8px;">
                    ${escapeHtml(r.summary || r.explanation || 'No details')}
                </div>
                <div style="display: flex; gap: 8px; font-size: 11px; opacity: 0.8;">
                    <span>📍 ${escapeHtml(locName)}</span>
                    ${seg.distance_km ? `<span>📏 ${seg.distance_km}km</span>` : ''}
                </div>
            </div>
        `, { className: 'premium-popup' });
        
        state.segmentMarkers.push(marker);
    });
}

// ============ JOURNEY TRACKING (Real GPS) ============
function handleStartJourney() {
    if (!navigator.geolocation) {
        showAlert('error', '❌ GPS Required', 'Your browser does not support GPS. Journey tracking requires location access.');
        return;
    }

    state.journeyActive = true;
    state.currentSegmentIndex = 0;
    state.confirmedCheckpoints = new Set();
    state.lastGpsTime = Date.now();

    document.getElementById('btnStartJourney').classList.add('hidden');
    document.getElementById('btnStopJourney').classList.remove('hidden');
    document.getElementById('journeyTracker').classList.remove('hidden');
    document.getElementById('btnSOS')?.classList.remove('hidden');

    // Cache analysis data for offline use
    cacheAnalysisData();

    // Initialize totals
    document.getElementById('jCheckpointsTotal').textContent = state.segments.length;
    updateJourneyUI();

    // Start real GPS tracking
    state.gpsWatchId = navigator.geolocation.watchPosition(
        (pos) => onGpsUpdate(pos),
        (err) => {
            console.error('GPS error:', err);
            const gpsEl = document.getElementById('jGpsStatus');
            if (gpsEl) gpsEl.textContent = '❌ GPS Error';
        },
        { enableHighAccuracy: true, timeout: 15000, maximumAge: 3000 }
    );

    // Monitor GPS signal loss
    state.gpsLostTimer = setInterval(() => {
        if (!state.journeyActive) return;
        const timeSinceGps = Date.now() - (state.lastGpsTime || Date.now());
        if (timeSinceGps > 5 * 60 * 1000) { // 5 minutes no GPS
            if (typeof SOS !== 'undefined') SOS.showSOSOverlay('gps_lost');
            clearInterval(state.gpsLostTimer);
        }
    }, 30000);

    showAlert('success', '🛡️ Journey Started', 'GPS tracking is active. You will receive safety alerts as you travel.');
}

function onGpsUpdate(pos) {
    if (!state.journeyActive) return;
    const userLat = pos.coords.latitude;
    const userLng = pos.coords.longitude;
    state.lastGpsPosition = { lat: userLat, lng: userLng };
    state.lastGpsTime = Date.now();

    // Update GPS status
    const gpsEl = document.getElementById('jGpsStatus');
    if (gpsEl) gpsEl.textContent = `📡 GPS Active (±${Math.round(pos.coords.accuracy)}m)`;

    // Update live position marker on map
    if (state.liveMarker) {
        state.liveMarker.setLatLng([userLat, userLng]);
    } else {
        state.liveMarker = L.marker([userLat, userLng], {
            icon: L.divIcon({
                className: 'live-position-marker-container',
                html: `
                    <div style="position: relative;">
                        <div style="width: 24px; height: 24px; background: rgba(139, 92, 246, 0.3); border-radius: 50%; position: absolute; top: -12px; left: -12px; animation: pulse-live 1.5s infinite;"></div>
                        <div style="width: 12px; height: 12px; background: #8b5cf6; border: 2px solid white; border-radius: 50%; position: absolute; top: -6px; left: -6px; box-shadow: 0 0 10px #8b5cf6;"></div>
                    </div>
                `,
                iconSize: [0, 0],
                iconAnchor: [0, 0],
            }),
            zIndexOffset: 9999,
        }).addTo(state.map);
    }

    // Check proximity to each unconfirmed checkpoint
    let closestIdx = -1;
    let closestDist = Infinity;

    for (let i = 0; i < state.segments.length; i++) {
        if (state.confirmedCheckpoints.has(i)) continue;
        const seg = state.segments[i];
        const midIdx = Math.floor(seg.coordinates.length / 2);
        const cpLat = seg.coordinates[midIdx][0];
        const cpLng = seg.coordinates[midIdx][1];
        const dist = haversineKm([userLat, userLng], [cpLat, cpLng]);

        if (dist < closestDist) {
            closestDist = dist;
            closestIdx = i;
        }

        // Within 200m = checkpoint confirmed
        if (dist <= 0.2) {
            confirmCheckpoint(i);
        }
    }

    // Update current segment to the closest unconfirmed one
    if (closestIdx >= 0) state.currentSegmentIndex = closestIdx;

    // Auto-SOS: if entering UNSAFE and not acknowledged
    if (state.analysisResults && closestIdx >= 0 && closestDist <= 0.5) {
        const result = state.analysisResults.segment_results[closestIdx];
        if (result && (result.safety_status || '').toUpperCase() === 'UNSAFE') {
            if (!state._unsafeAlerted?.[closestIdx]) {
                if (!state._unsafeAlerted) state._unsafeAlerted = {};
                state._unsafeAlerted[closestIdx] = true;
                showAlert('unsafe', '🚨 Entering UNSAFE Area', result.explanation || 'Exercise extreme caution. Press SOS if you feel threatened.');
                // Auto-SOS in 60 seconds if not dismissed
                setTimeout(() => {
                    if (state.journeyActive && !state.confirmedCheckpoints.has(closestIdx)) {
                        if (typeof SOS !== 'undefined') SOS.showSOSOverlay('unsafe_no_ack');
                    }
                }, 60000);
            }
        }
    }

    // Check if all checkpoints confirmed = journey complete
    if (state.confirmedCheckpoints.size >= state.segments.length) {
        showAlert('success', '✅ Journey Complete!', 'You have safely reached your destination! All checkpoints confirmed.');
        handleStopJourney();
        return;
    }

    updateJourneyUI();
    // Pan map to user position
    state.map.panTo([userLat, userLng], { animate: true, duration: 0.5 });
}

function confirmCheckpoint(idx) {
    if (state.confirmedCheckpoints.has(idx)) return;
    state.confirmedCheckpoints.add(idx);

    const seg = state.segments[idx];
    const locName = seg?.location_name || `Checkpoint ${idx + 1}`;

    // Visual feedback: highlight the confirmed segment
    if (state.segmentLayers[idx]) {
        state.segmentLayers[idx].setStyle({ weight: 10, opacity: 1 });
    }
    // Change marker to confirmed style
    if (state.segmentMarkers?.[idx]) {
        state.segmentMarkers[idx].setIcon(L.divIcon({
            className: 'premium-marker confirmed',
            html: `
                <div style="background: #10b981; width: 22px; height: 22px; border-radius: 50%; border: 3px solid white; box-shadow: 0 0 15px #10b981; display: flex; align-items: center; justify-content: center; color: white; font-size: 10px;">
                    ✓
                </div>
            `,
            iconSize: [22, 22], iconAnchor: [11, 11],
        }));
    }

    // Show alert with safety info
    if (state.analysisResults) {
        const result = state.analysisResults.segment_results[idx];
        if (result) {
            const status = (result.safety_status || '').toUpperCase();
            if (status === 'UNSAFE') {
                showAlert('unsafe', `🚨 Checkpoint ${idx + 1} — ${locName}`, result.explanation || 'UNSAFE area. Stay alert!');
            } else if (status === 'CAUTION') {
                showAlert('caution', `⚡ Checkpoint ${idx + 1} — ${locName}`, result.explanation || 'Exercise caution.');
            } else {
                showAlert('success', `✅ Checkpoint ${idx + 1} — ${locName}`, 'Safe area. Continue your journey.');
            }
        }
    }

    updateJourneyUI();
}

function handleStopJourney() {
    state.journeyActive = false;
    // Stop GPS tracking
    if (state.gpsWatchId !== null) {
        navigator.geolocation.clearWatch(state.gpsWatchId);
        state.gpsWatchId = null;
    }
    if (state.gpsLostTimer) { clearInterval(state.gpsLostTimer); state.gpsLostTimer = null; }
    // Remove live marker
    if (state.liveMarker) { state.map.removeLayer(state.liveMarker); state.liveMarker = null; }
    state._unsafeAlerted = {};

    document.getElementById('btnStopJourney').classList.add('hidden');
    document.getElementById('btnStartJourney').classList.remove('hidden');
    document.getElementById('journeyTracker').classList.add('hidden');
    document.getElementById('btnSOS')?.classList.add('hidden');
}

function updateJourneyUI() {
    const confirmed = state.confirmedCheckpoints.size;
    const total = state.segments.length;
    const idx = state.currentSegmentIndex;

    // Current segment info
    const currentSeg = state.segments[idx];
    const currentName = currentSeg?.location_name || `Segment ${idx + 1}`;
    const jCurrent = document.getElementById('jCurrentSeg');
    if (jCurrent) jCurrent.textContent = `Seg ${idx + 1} — ${currentName}`;

    // Next unconfirmed segment
    let nextIdx = -1;
    for (let i = idx + 1; i < total; i++) {
        if (!state.confirmedCheckpoints.has(i)) { nextIdx = i; break; }
    }
    if (nextIdx < 0 && idx < total - 1) nextIdx = idx + 1;
    const jNext = document.getElementById('jNextSeg');
    const jDist = document.getElementById('jDistNext');
    const jEta = document.getElementById('jEtaNext');

    if (nextIdx >= 0 && state.segments[nextIdx]) {
        const nextSeg = state.segments[nextIdx];
        const nextName = nextSeg.location_name || `Segment ${nextIdx + 1}`;
        if (jNext) jNext.textContent = `Seg ${nextIdx + 1} — ${nextName}`;

        // Distance to next checkpoint
        if (state.lastGpsPosition && nextSeg.coordinates) {
            const midIdx = Math.floor(nextSeg.coordinates.length / 2);
            const dist = haversineKm(
                [state.lastGpsPosition.lat, state.lastGpsPosition.lng],
                [nextSeg.coordinates[midIdx][0], nextSeg.coordinates[midIdx][1]]
            );
            if (jDist) jDist.textContent = dist < 1 ? `${Math.round(dist * 1000)}m` : `${dist.toFixed(1)}km`;
            // ETA assuming ~40 km/h average
            const etaMin = Math.round((dist / 40) * 60);
            if (jEta) jEta.textContent = etaMin < 1 ? '<1 min' : `~${etaMin} min`;
        }
    } else {
        if (jNext) jNext.textContent = 'Destination';
        if (jDist) jDist.textContent = '--';
        if (jEta) jEta.textContent = '--';
    }

    // Safety status
    if (state.analysisResults) {
        const result = state.analysisResults.segment_results[idx];
        if (result) {
            const badge = document.getElementById('currentSafety');
            const status = (result.safety_status || 'UNKNOWN').toUpperCase();
            badge.textContent = status;
            badge.className = `stat-value safety-badge ${status.toLowerCase()}`;
        }
    }

    // Progress
    const jDone = document.getElementById('jCheckpointsDone');
    const jTotal = document.getElementById('jCheckpointsTotal');
    const jPct = document.getElementById('jProgressPct');
    const jBar = document.getElementById('jProgressBar');
    if (jDone) jDone.textContent = confirmed;
    if (jTotal) jTotal.textContent = total;
    const pct = total > 0 ? Math.round((confirmed / total) * 100) : 0;
    if (jPct) jPct.textContent = `${pct}%`;
    if (jBar) jBar.style.width = `${pct}%`;
}

// ============ OFFLINE DATA CACHING ============
function cacheAnalysisData() {
    if (!state.analysisResults || !state.segments) return;
    try {
        const cache = {
            segments: state.segments,
            results: state.analysisResults,
            origin: state.originName,
            destination: state.destinationName,
            timestamp: Date.now(),
        };
        localStorage.setItem('eps_cached_route', JSON.stringify(cache));
        console.log('📦 Route data cached for offline use');
    } catch (e) { console.error('Cache failed:', e); }
}

function loadCachedData() {
    try {
        const raw = localStorage.getItem('eps_cached_route');
        if (!raw) return null;
        return JSON.parse(raw);
    } catch { return null; }
}

// ============ CLEAR ============
function handleClearRoute() {
    clearRouteDisplay();
    // Remove route picker popup if present
    document.getElementById('routePickerPopup')?.remove();
    state.originLatLng = null;
    state.destinationLatLng = null;
    state.originName = '';
    state.destinationName = '';
    state.routeCoordinates = [];
    state.segments = [];
    state.analysisResults = null;
    state.allRoutes = [];
    state.markers.forEach(m => state.map.removeLayer(m));
    state.markers = [];
    document.getElementById('originInput').value = '';
    document.getElementById('destinationInput').value = '';
    document.getElementById('originClear').classList.add('hidden');
    document.getElementById('destClear').classList.add('hidden');
    document.getElementById('controlPanel').classList.add('hidden');
    document.getElementById('resultsPanel').classList.add('hidden');
    document.getElementById('journeyTracker').classList.add('hidden');
    document.getElementById('btnStartJourney').classList.add('hidden');
    document.getElementById('btnStopJourney').classList.add('hidden');
    handleStopJourney();
}

function clearRouteDisplay() {
    if (state.routeLayer) { state.map.removeLayer(state.routeLayer); state.routeLayer = null; }
    state.segmentLayers.forEach(l => state.map.removeLayer(l));
    state.segmentLayers = [];
    if (state.segmentMarkers) { state.segmentMarkers.forEach(m => state.map.removeLayer(m)); state.segmentMarkers = []; }
    if (state.altRouteLayers) { state.altRouteLayers.forEach(l => state.map.removeLayer(l)); state.altRouteLayers = []; }
}

// ============ ALERTS ============
function showAlert(type, title, message) {
    const toast = document.getElementById('alertToast');
    const icon = document.querySelector('.alert-icon');
    const titleEl = document.getElementById('alertTitle');
    const msgEl = document.getElementById('alertMessage');

    toast.className = 'alert-toast';
    switch (type) {
        case 'unsafe': toast.classList.add('unsafe-alert'); icon.textContent = '🚨'; break;
        case 'caution': toast.classList.add('caution-alert'); icon.textContent = '⚡'; break;
        case 'error': toast.classList.add('unsafe-alert'); icon.textContent = '❌'; break;
        case 'success': icon.textContent = '✅'; break;
        case 'info': icon.textContent = '🗺️'; break;
        default: icon.textContent = '⚠️';
    }

    titleEl.textContent = title;
    msgEl.textContent = message;
    toast.classList.remove('hidden');
    clearTimeout(state.alertTimeout);
    state.alertTimeout = setTimeout(() => hideAlert(), 5000);
}

function hideAlert() {
    document.getElementById('alertToast').classList.add('hidden');
}

// ============ HELPERS ============
function formatDistance(m) { return m >= 1000 ? `${(m / 1000).toFixed(1)} km` : `${Math.round(m)} m`; }
function formatDuration(s) {
    const mins = Math.round(s / 60);
    return mins >= 60 ? `${Math.floor(mins / 60)}h ${mins % 60}m` : `${mins} min`;
}
function getStatusColor(s) {
    switch (s) { case 'SAFE': return '#10b981'; case 'CAUTION': return '#f59e0b'; case 'UNSAFE': return '#ef4444'; default: return '#6b7280'; }
}
function getStatusIcon(s) {
    switch (s) { case 'SAFE': return '🟢'; case 'CAUTION': return '🟡'; case 'UNSAFE': return '🔴'; default: return '⚪'; }
}
function generateId() {
    return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, c => {
        const r = (Math.random() * 16) | 0;
        return (c === 'x' ? r : (r & 0x3) | 0x8).toString(16);
    });
}
function escapeHtml(str) {
    const div = document.createElement('div');
    div.textContent = str || '';
    return div.innerHTML;
}

// ============ LIVE GPS TRACKING ============
/**
 * Start watching the user's real GPS position.
 * Shows a blue pulsing dot on the map and updates trip stats.
 * Call when journey begins, stop when journey ends.
 */
function startLiveTracking() {
    if (!navigator.geolocation) {
        showAlert('info', 'GPS Not Available', 'Your browser does not support geolocation.');
        return;
    }

    state.journeyStartTime = new Date().toISOString();
    state.tripDistanceKm = 0;
    state.avgPaceMinKm = null;
    state._paceReadings = [];
    state.offlineSince = null;

    // Blue pulsing live-position marker
    const liveDotHtml = `<div style="
        width:16px; height:16px; background:#3b82f6; border-radius:50%;
        border: 3px solid white; box-shadow: 0 0 0 4px rgba(59,130,246,0.3);
        animation: livePulse 1.5s ease-in-out infinite;
    "></div>`;

    // Inject CSS once
    if (!document.getElementById('liveTrackingStyle')) {
        const style = document.createElement('style');
        style.id = 'liveTrackingStyle';
        style.textContent = `@keyframes livePulse {
            0%,100% { box-shadow: 0 0 0 4px rgba(59,130,246,0.3); }
            50%      { box-shadow: 0 0 0 10px rgba(59,130,246,0); }
        }`;
        document.head.appendChild(style);
    }

    const liveIcon = L.divIcon({ html: liveDotHtml, className: '', iconSize: [16, 16], iconAnchor: [8, 8] });
    let gpsLostTimeout = null;
    const GPS_LOST_THRESHOLD_MS = 60000; // 60 sec without GPS update = "offline"
    const GPS_SOS_THRESHOLD_MS  = 120000; // 120 sec = trigger SOS

    function resetGpsTimer() {
        clearTimeout(gpsLostTimeout);
        state.offlineSince = null;
        gpsLostTimeout = setTimeout(() => {
            state.offlineSince = new Date().toISOString();
            showAlert('caution', 'GPS Signal Lost', 'Cannot detect your position. Are you safe?');

            // After another minute with no GPS → trigger SOS
            gpsLostTimeout = setTimeout(() => {
                if (state.journeyActive) {
                    SOS.showSOSOverlay('gps_lost');
                }
            }, GPS_SOS_THRESHOLD_MS - GPS_LOST_THRESHOLD_MS);
        }, GPS_LOST_THRESHOLD_MS);
    }

    state.gpsWatchId = navigator.geolocation.watchPosition(
        (pos) => {
            resetGpsTimer();
            const { latitude: lat, longitude: lng, speed } = pos.coords;
            const now = Date.now();
            const newLatLng = L.latLng(lat, lng);

            // Pan map to follow user
            state.map.panTo(newLatLng, { animate: true, duration: 0.8 });

            // Update or create live marker
            if (state.liveMarker) {
                state.liveMarker.setLatLng(newLatLng);
            } else {
                state.liveMarker = L.marker(newLatLng, { icon: liveIcon, zIndexOffset: 1000 })
                    .addTo(state.map)
                    .bindPopup('📍 Your live position');
            }

            // Calculate distance from last known position
            if (state.lastGpsPosition) {
                const lastLatLng = L.latLng(
                    state.lastGpsPosition.latitude,
                    state.lastGpsPosition.longitude
                );
                const segKm = lastLatLng.distanceTo(newLatLng) / 1000;
                if (segKm > 0.005) { // ignore micro-movements < 5m
                    state.tripDistanceKm = (state.tripDistanceKm || 0) + segKm;

                    // Compute pace (min/km) from elapsed time
                    const elapsedMin = (now - state.lastGpsTime) / 60000;
                    const pace = elapsedMin / segKm;
                    if (pace > 0.5 && pace < 60) { // sanity: 1km/60min to 120km/h
                        state._paceReadings.push(pace);
                        if (state._paceReadings.length > 10) state._paceReadings.shift();
                        state.avgPaceMinKm = state._paceReadings.reduce((a, b) => a + b, 0) / state._paceReadings.length;
                    }
                }
            }

            state.lastGpsPosition = { latitude: lat, longitude: lng };
            state.lastGpsTime = now;
        },
        (err) => {
            console.warn('GPS error:', err.message);
            if (!state.offlineSince) {
                state.offlineSince = new Date().toISOString();
            }
        },
        {
            enableHighAccuracy: true,
            maximumAge: 5000,
            timeout: 15000
        }
    );

    resetGpsTimer();
    console.log('🛰️ Live GPS tracking started');
}

function stopLiveTracking() {
    if (state.gpsWatchId !== null) {
        navigator.geolocation.clearWatch(state.gpsWatchId);
        state.gpsWatchId = null;
    }
    if (state.liveMarker) {
        state.map.removeLayer(state.liveMarker);
        state.liveMarker = null;
    }
    state.journeyStartTime = null;
    console.log('🛰️ Live GPS tracking stopped');
}

// ============ AUTO-WIRE LIVE TRACKING TO JOURNEY START/STOP ============
// Patch existing journey start / end buttons to call startLiveTracking / stopLiveTracking
function bootJourneyTrackingRuntime() {
    if (window.__EPS_JOURNEY_TRACKING_BOOTED__) return;
    window.__EPS_JOURNEY_TRACKING_BOOTED__ = true;
    // Find journey start button (may be called via various IDs)
    const startIds = ['btnStartJourney', 'startJourneyBtn', 'btnStart'];
    const stopIds  = ['btnStopJourney',  'stopJourneyBtn',  'btnStop', 'btnEndJourney'];

    startIds.forEach(id => {
        document.getElementById(id)?.addEventListener('click', () => {
            if (!state.gpsWatchId) startLiveTracking();
        });
    });
    stopIds.forEach(id => {
        document.getElementById(id)?.addEventListener('click', () => {
            stopLiveTracking();
        });
    });
}

window.EPSBootJourneyTracking = bootJourneyTrackingRuntime;

if (!window.__EPS_REACT_SHELL__) {
    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', bootJourneyTrackingRuntime);
    } else {
        bootJourneyTrackingRuntime();
    }
}
