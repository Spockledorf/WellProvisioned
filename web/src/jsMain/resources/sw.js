// Well Provisioned web app: keeps the app's own files so it opens offline. Network first, so an
// update shows on the next open with a connection; the cache is the fallback. Every request asks
// the site whether the file changed ("no-cache"), as GitHub Pages lets browsers reuse files for
// 10 minutes; an unchanged file costs a short "not modified" answer. Only this site's files:
// requests to GitHub (sync) are never cached here.
var CACHE = 'well-provisioned-v2';
var FILES = ['./', 'index.html', 'app.js', 'styles.css', 'manifest.webmanifest', 'icon-180.png', 'icon-512.png'];

self.addEventListener('install', function (e) {
  e.waitUntil(caches.open(CACHE).then(function (c) { return c.addAll(FILES); }).then(function () { return self.skipWaiting(); }));
});

self.addEventListener('activate', function (e) {
  e.waitUntil(caches.keys().then(function (keys) {
    return Promise.all(keys.filter(function (k) { return k !== CACHE; }).map(function (k) { return caches.delete(k); }));
  }).then(function () { return self.clients.claim(); }));
});

self.addEventListener('fetch', function (e) {
  if (e.request.method !== 'GET' || new URL(e.request.url).origin !== location.origin) return;
  e.respondWith(caches.open(CACHE).then(function (cache) {
    return fetch(e.request, { cache: 'no-cache' }).then(function (res) {
      if (res.ok) cache.put(e.request, res.clone());
      return res;
    }).catch(function () {
      return cache.match(e.request, { ignoreSearch: true }).then(function (r) { return r || Response.error(); });
    });
  }));
});
