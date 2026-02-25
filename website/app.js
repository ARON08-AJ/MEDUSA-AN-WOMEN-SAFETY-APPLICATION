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
};

// ============ INIT ============
document.addEventListener('DOMContentLoaded', () => {
    initMap();
    initAutocomplete();
    bindEvents();
    checkOnlineStatus();
});

function initMap() {
    state.map = L.map('map', {
        zoomControl: true,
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
    document.getElementById('btnCloseResults').addEventListener('click', () => {
        document.getElementById('resultsPanel').classList.add('hidden');
    });
    document.getElementById('btnDismissAlert').addEventListener('click', () => {
        document.getElementById('alertToast').classList.add('hidden');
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
}

// ============ MAP INTERACTIONS ============
function handleMapClick(latlng) {
    if (!state.originLatLng) {
        state.originLatLng = latlng;
        state.originName = `${latlng.lat.toFixed(5)}, ${latlng.lng.toFixed(5)}`;
        addMarker(latlng, 'origin', '📍 Start');
        document.getElementById('originInput').value = state.originName;
        document.getElementById('originClear').classList.remove('hidden');
    } else if (!state.destinationLatLng) {
        state.destinationLatLng = latlng;
        state.destinationName = `${latlng.lat.toFixed(5)}, ${latlng.lng.toFixed(5)}`;
        addMarker(latlng, 'destination', '🏁 End');
        document.getElementById('destinationInput').value = state.destinationName;
        document.getElementById('destClear').classList.remove('hidden');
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
        showAlert('info', '🗺️ Finding Route', 'Calculating the best route...');
        const route = await fetchRoute(state.originLatLng, state.destinationLatLng);
        displayRoute(route);
        hideAlert();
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

async function fetchRoute(origin, destination) {
    // Use OSRM (free, no API key needed) for routing
    const url = `https://router.project-osrm.org/route/v1/foot/${origin.lng},${origin.lat};${destination.lng},${destination.lat}?overview=full&geometries=geojson&steps=true`;
    const res = await fetch(url);

    if (!res.ok) {
        const errText = await res.text().catch(() => '');
        throw new Error(`Route service error ${res.status}: ${errText}`);
    }

    const data = await res.json();
    if (!data.routes || data.routes.length === 0) {
        throw new Error('No route found between these locations');
    }

    const route = data.routes[0];
    const coords = route.geometry.coordinates.map(c => [c[1], c[0]]); // [lat, lng]

    return {
        coordinates: coords,
        distance: route.distance || 0,
        duration: route.duration || 0,
    };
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
    const chunkSize = CONFIG.SEGMENT_CHUNK_SIZE;

    for (let i = 0; i < coordinates.length - 1; i += chunkSize) {
        const startIdx = i;
        const endIdx = Math.min(i + chunkSize, coordinates.length - 1);
        state.segments.push({
            segment_id: generateId(),
            road_name: `${state.originName || 'A'} → ${state.destinationName || 'B'} (Seg ${state.segments.length + 1})`,
            start_lat: coordinates[startIdx][0],
            start_lng: coordinates[startIdx][1],
            end_lat: coordinates[endIdx][0],
            end_lng: coordinates[endIdx][1],
            segment_order: state.segments.length,
            coordinates: coordinates.slice(startIdx, endIdx + 1),
        });
    }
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

/** Phase 1 helper: Fetch geo + POI for one segment (no AI call) */
async function scanSegment(seg) {
    const midIdx = Math.floor(seg.coordinates.length / 2);
    const lat = seg.coordinates[midIdx][0];
    const lng = seg.coordinates[midIdx][1];

    let geoData = { road: '', suburb: '', city: '' };
    let poiData = { bars_and_pubs: 0, alcohol_shops: 0, police_stations: 0, hospitals: 0 };

    try {
        const [geoRes, poiRes] = await Promise.all([
            fetch(`${CONFIG.API_BASE}/reverse-geocode?lat=${lat}&lng=${lng}`).catch(() => null),
            fetch(`${CONFIG.API_BASE}/places?lat=${lat}&lng=${lng}`).catch(() => null)
        ]);
        if (geoRes && geoRes.ok) { try { geoData = await geoRes.json(); } catch { } }
        if (poiRes && poiRes.ok) { try { poiData = await poiRes.json(); } catch { } }
    } catch { }

    return {
        road: geoData.road || '',
        suburb: geoData.suburb || '',
        city: geoData.city || '',
        poiData, lat, lng
    };
}

/** Phase 3 helper: Analyze one area — search + AI (or heuristic) */
async function analyzeArea(area) {
    const { suburb, city, segments } = area;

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

    // HEURISTIC: Skip AI for obvious cases
    if (totalRisk === 0 && !hasCrimeNews) {
        const areaName = suburb || city || 'This area';
        if (maxPolice > 0) {
            return {
                safety_status: 'SAFE', confidence: 0.85,
                summary: `${areaName} has no bars/liquor shops and police presence nearby.`,
                explanation: `No alcohol-related risk multipliers detected in ${areaName}. Police stations are nearby providing security coverage. No concerning crime reports found in recent news.`,
                keywords: ['safe area', 'police presence'], crime_types: [],
                sources: webData, sources_count: webData.length, _heuristic: true
            };
        } else {
            return {
                safety_status: 'CAUTION', confidence: 0.70,
                summary: `${areaName} has no bars but also no emergency services nearby.`,
                explanation: `While there are no alcohol-related risks in ${areaName}, the area lacks police stations and hospitals. Exercise normal caution especially at night.`,
                keywords: ['isolated', 'no emergency services'], crime_types: [],
                sources: webData, sources_count: webData.length, _heuristic: true
            };
        }
    }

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
                poi_data: { bars_and_pubs: maxBars, alcohol_shops: maxAlcohol, police_stations: maxPolice, hospitals: maxHospitals }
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
    if (state.segments.length === 0) {
        showAlert('warning', '⚠️ No Route', 'Find a route first before analyzing.');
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

    try {
        // ═══════════════════════════════════════════════
        //  PHASE 1: Scan ALL segments (geo + POI) — hyper-parallel
        // ═══════════════════════════════════════════════
        progressText.textContent = `📡 Phase 1/3 — Scanning ${total} segments (geo + POI)...`;
        const scanData = new Array(total);
        const scanBatch = 20; // 20 segments scanned at once

        for (let i = 0; i < total; i += scanBatch) {
            const end = Math.min(i + scanBatch, total);
            const batch = [];
            for (let j = i; j < end; j++) batch.push(scanSegment(state.segments[j]));
            const results = await Promise.all(batch);
            results.forEach((r, idx) => { scanData[i + idx] = r; });
            const pct = (Math.min(i + scanBatch, total) / total) * 30;
            progressBar.style.width = `${pct}%`;
            progressDetails.textContent = `📍 ${Math.min(i + scanBatch, total)}/${total} segments scanned`;
        }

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
            const result = await analyzeArea(area);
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

            const areaResults = await Promise.all(batch.map(area => analyzeArea(area)));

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
                <span class="segment-number">Segment ${idx + 1}</span>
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
    if (state.routeLayer) { state.map.removeLayer(state.routeLayer); state.routeLayer = null; }

    results.forEach((r, idx) => {
        const seg = state.segments[idx];
        if (!seg || !seg.coordinates) return;
        const status = (r.safety_status || 'UNKNOWN').toUpperCase();
        const color = getStatusColor(status);
        const line = L.polyline(seg.coordinates, {
            color, weight: 6, opacity: 0.9, smoothFactor: 1,
        }).addTo(state.map);
        line.bindPopup(`
            <div style="font-family:Inter,sans-serif;">
                <b>Segment ${idx + 1}</b><br>
                Status: <b style="color:${color}">${status}</b><br>
                Confidence: ${((r.confidence || 0) * 100).toFixed(0)}%<br>
                ${r.summary || ''}
            </div>
        `);
        state.segmentLayers.push(line);
    });
}

// ============ JOURNEY TRACKING ============
function handleStartJourney() {
    state.journeyActive = true;
    state.currentSegmentIndex = 0;
    document.getElementById('btnStartJourney').classList.add('hidden');
    document.getElementById('btnStopJourney').classList.remove('hidden');
    document.getElementById('journeyTracker').classList.remove('hidden');
    updateJourneyUI();
    simulateJourney();
}

function handleStopJourney() {
    state.journeyActive = false;
    document.getElementById('btnStopJourney').classList.add('hidden');
    document.getElementById('btnStartJourney').classList.remove('hidden');
    document.getElementById('journeyTracker').classList.add('hidden');
}

function simulateJourney() {
    if (!state.journeyActive) return;
    if (state.currentSegmentIndex >= state.segments.length) {
        showAlert('success', '✅ Journey Complete', 'You have safely reached your destination!');
        handleStopJourney();
        return;
    }

    updateJourneyUI();

    if (state.analysisResults) {
        const result = state.analysisResults.segment_results[state.currentSegmentIndex];
        if (result) {
            const status = (result.safety_status || '').toUpperCase();
            if (status === 'UNSAFE') showAlert('unsafe', '🚨 Entering Unsafe Area', result.explanation || 'Exercise extreme caution.');
            else if (status === 'CAUTION') showAlert('caution', '⚡ Exercise Caution', result.explanation || 'Stay alert.');
        }
    }

    if (state.segmentLayers[state.currentSegmentIndex]) {
        state.segmentLayers[state.currentSegmentIndex].setStyle({ weight: 10, opacity: 1 });
    }

    state.currentSegmentIndex++;
    setTimeout(() => simulateJourney(), 3000);
}

function updateJourneyUI() {
    document.getElementById('currentSegment').textContent = `${state.currentSegmentIndex + 1} / ${state.segments.length}`;
    if (state.analysisResults) {
        const result = state.analysisResults.segment_results[state.currentSegmentIndex];
        if (result) {
            const badge = document.getElementById('currentSafety');
            const status = (result.safety_status || 'UNKNOWN').toUpperCase();
            badge.textContent = status;
            badge.className = `stat-value safety-badge ${status.toLowerCase()}`;
        }
    }
}

// ============ CLEAR ============
function handleClearRoute() {
    clearRouteDisplay();
    state.originLatLng = null;
    state.destinationLatLng = null;
    state.originName = '';
    state.destinationName = '';
    state.routeCoordinates = [];
    state.segments = [];
    state.analysisResults = null;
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
