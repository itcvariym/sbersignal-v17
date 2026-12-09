const CACHE_NAME = 'sber-signal-v16';
const STATIC_ASSETS = [
  '/',
  '/index.html',
  '/manifest.json',
  '/icon-192.png',
  '/icon-512.png',
  'https://unpkg.com/lightweight-charts@4.2.0/dist/lightweight-charts.standalone.production.js'
];

const MOEX_API_PATTERN = /^https:\/\/iss\.moex\.com\/iss\//;
const UNPKG_PATTERN = /^https:\/\/unpkg\.com\//;

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => {
      return cache.addAll(STATIC_ASSETS.map(url => new Request(url, { credentials: 'omit' })));
    }).catch(err => console.log('[SW] Install cache failed:', err))
  );
  self.skipWaiting();
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys().then((keys) => {
      return Promise.all(
        keys.filter(key => key !== CACHE_NAME).map(key => caches.delete(key))
      );
    })
  );
  self.clients.claim();
});

self.addEventListener('fetch', (event) => {
  const { request } = event;
  const url = request.url;

  if (request.method !== 'GET') return;

  // MOEX API - Network first, cache fallback (short TTL)
  if (MOEX_API_PATTERN.test(url)) {
    event.respondWith(networkFirstThenCache(request, CACHE_NAME, 60000));
    return;
  }

  // unpkg CDN - Cache first (immutable versioned)
  if (UNPKG_PATTERN.test(url)) {
    event.respondWith(cacheFirst(request, CACHE_NAME));
    return;
  }

  // Static assets - Cache first
  event.respondWith(cacheFirst(request, CACHE_NAME));
});

async function cacheFirst(request, cacheName) {
  const cache = await caches.open(cacheName);
  const cached = await cache.match(request);
  if (cached) return cached;

  try {
    const response = await fetch(request);
    if (response.ok) cache.put(request, response.clone());
    return response;
  } catch (err) {
    return new Response('Offline', { status: 503, statusText: 'Offline' });
  }
}

async function networkFirstThenCache(request, cacheName, maxAgeMs) {
  const cache = await caches.open(cacheName);
  try {
    const response = await fetch(request);
    if (response.ok) {
      const cloned = response.clone();
      const headers = new Headers(cloned.headers);
      headers.set('sw-cached-at', Date.now().toString());
      const cachedResponse = new Response(cloned.body, {
        status: cloned.status,
        statusText: cloned.statusText,
        headers
      });
      cache.put(request, cachedResponse);
    }
    return response;
  } catch (err) {
    const cached = await cache.match(request);
    if (cached) {
      const cachedAt = parseInt(cached.headers.get('sw-cached-at') || '0');
      if (Date.now() - cachedAt < maxAgeMs) {
        const response = cached.clone();
        response.headers.set('x-sw-stale', 'true');
        return response;
      }
    }
    return new Response(JSON.stringify({ error: 'Offline', cached: !!cached }), {
      status: 503,
      headers: { 'Content-Type': 'application/json' }
    });
  }
}

self.addEventListener('message', (event) => {
  if (event.data === 'skipWaiting') self.skipWaiting();
});