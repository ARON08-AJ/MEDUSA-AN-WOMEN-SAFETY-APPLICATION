import { useEffect, useState } from 'react';

const legacyScripts = [
  {
    id: 'leaflet-runtime',
    src: 'https://unpkg.com/leaflet@1.9.4/dist/leaflet.js',
  },
  { id: 'eps-auth-runtime', src: '/auth.js?v=22' },
  { id: 'eps-sos-runtime', src: '/sos.js?v=22' },
  { id: 'eps-app-runtime', src: '/app.js?v=22' },
];

function loadScript({ id, src }) {
  const existing = document.getElementById(id);
  if (existing?.dataset.loaded === 'true') return Promise.resolve();

  return new Promise((resolve, reject) => {
    if (existing) {
      existing.addEventListener('load', () => resolve(), { once: true });
      existing.addEventListener('error', () => reject(new Error(`Failed to load ${src}`)), { once: true });
      return;
    }

    const script = document.createElement('script');
    script.id = id;
    script.src = src;
    script.async = false;
    script.onload = () => {
      script.dataset.loaded = 'true';
      resolve();
    };
    script.onerror = () => reject(new Error(`Failed to load ${src}`));
    document.body.appendChild(script);
  });
}

function getShellBody(html) {
  const doc = new DOMParser().parseFromString(html, 'text/html');
  doc.body.querySelectorAll('script').forEach((script) => script.remove());
  return doc.body.innerHTML;
}

export default function App() {
  const [shellHtml, setShellHtml] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    let active = true;

    async function loadShell() {
      try {
        const response = await fetch('/shell.html?v=22', { cache: 'no-cache' });
        if (!response.ok) throw new Error(`Shell request failed with ${response.status}`);
        const html = await response.text();
        if (active) setShellHtml(getShellBody(html));
      } catch (err) {
        console.error(err);
        if (active) setError('Unable to load the Women Safety EPS app shell.');
      }
    }

    loadShell();

    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (!shellHtml || window.__womenSafetyLegacyLoaded) return;
    window.__womenSafetyLegacyLoaded = true;
    window.__EPS_REACT_SHELL__ = true;

    legacyScripts.reduce(
      (chain, script) => chain.then(() => loadScript(script)),
      Promise.resolve(),
    )
      .then(() => {
        window.EPSBootSOS?.();
        window.EPSBootAuth?.();
        window.EPSBootApp?.();
        window.EPSBootJourneyTracking?.();
      })
      .catch((err) => {
        console.error(err);
        setError('Unable to start the Women Safety EPS feature runtime.');
      });
  }, [shellHtml]);

  if (error) return <div className="react-shell-error">{error}</div>;
  if (!shellHtml) return <div className="react-shell-loading">Loading Women Safety EPS...</div>;

  return <div dangerouslySetInnerHTML={{ __html: shellHtml }} />;
}
