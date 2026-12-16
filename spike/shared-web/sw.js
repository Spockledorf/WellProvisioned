// M11 spike service worker: network first, falling back to the cache, so the app opens offline.
var CACHE = 'wp-spike-v1';
self.addEventListener('install', function () { self.skipWaiting(); });
self.addEventListener('activate', function (e) { e.waitUntil(self.clients.claim()); });
self.addEventListener('fetch', function (e) {
  if (e.request.method !== 'GET' || new URL(e.request.url).origin !== location.origin) return;
  e.respondWith(caches.open(CACHE).then(function (cache) {
    return fetch(e.request).then(function (res) {
      if (res.ok) cache.put(e.request, res.clone());
      return res;
    }).catch(function () {
      return cache.match(e.request, { ignoreSearch: true }).then(function (r) { return r || Response.error(); });
    });
  }));
});
