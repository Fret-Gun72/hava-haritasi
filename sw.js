// Hava Haritası - Service Worker
// Siteyi güncellediğinizde bu numarayı artırın (v2, v3...) ki eski önbellek silinsin.
const SURUM = 'hava-v1';
const KABUK = [
  './',
  './index.html',
  './manifest.json',
  './icon-192.png',
  './icon-512.png',
  'https://unpkg.com/leaflet@1.9.4/dist/leaflet.css',
  'https://unpkg.com/leaflet@1.9.4/dist/leaflet.js'
];

self.addEventListener('install', e => {
  e.waitUntil(caches.open(SURUM).then(c => c.addAll(KABUK)).then(() => self.skipWaiting()));
});

self.addEventListener('activate', e => {
  e.waitUntil(
    caches.keys()
      .then(anahtarlar => Promise.all(anahtarlar.filter(k => k !== SURUM).map(k => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', e => {
  if (e.request.method !== 'GET') return;
  const url = new URL(e.request.url);
  const kabukMu = url.origin === self.location.origin || url.hostname === 'unpkg.com';
  if (!kabukMu) return; // Hava, radar ve harita istekleri doğrudan internete gider

  // Önce internet, olmazsa önbellek: GitHub'daki güncellemeler hemen görünür
  e.respondWith(
    fetch(e.request)
      .then(yanit => {
        if (yanit.ok) {
          const kopya = yanit.clone();
          caches.open(SURUM).then(c => c.put(e.request, kopya));
        }
        return yanit;
      })
      .catch(() => caches.match(e.request).then(r => r || caches.match('./index.html')))
  );
});
