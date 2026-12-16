// M11 spike: small browser checks shared by both test pages (plain JS on purpose: it is throwaway).
window.wpSpike = {
  // WebAssembly GC is what Compose's Wasm build needs (Safari 18.2+). Same check as wasm-feature-detect.
  wasmGc: function () {
    try { return WebAssembly.validate(new Uint8Array([0, 97, 115, 109, 1, 0, 0, 0, 1, 5, 1, 95, 1, 120, 0])); }
    catch (e) { return false; }
  },

  // The same steps sync uses: PBKDF2-SHA256 with 600,000 rounds, AES-256-GCM with the sync AAD, gzip.
  cryptoTest: async function () {
    var enc = new TextEncoder();
    var t0 = performance.now();
    var base = await crypto.subtle.importKey('raw', enc.encode('correct horse battery'), 'PBKDF2', false, ['deriveKey']);
    var key = await crypto.subtle.deriveKey(
      { name: 'PBKDF2', salt: crypto.getRandomValues(new Uint8Array(16)), iterations: 600000, hash: 'SHA-256' },
      base, { name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
    var t1 = performance.now();
    var data = enc.encode(JSON.stringify({ recipes: new Array(300).fill('Spinach feta pizza: flour, yeast, spinach, feta') }));
    var gz = 'not available on this phone';
    if (typeof CompressionStream === 'function') {
      var zipped = new Uint8Array(await new Response(new Blob([data]).stream().pipeThrough(new CompressionStream('gzip'))).arrayBuffer());
      var back = new Uint8Array(await new Response(new Blob([zipped]).stream().pipeThrough(new DecompressionStream('gzip'))).arrayBuffer());
      gz = (back.length === data.length ? 'works' : 'MISMATCH') + ' (' + data.length + ' bytes to ' + zipped.length + ')';
    }
    var aad = enc.encode('well-provisioned-sync/1');
    var iv = crypto.getRandomValues(new Uint8Array(12));
    var sealed = await crypto.subtle.encrypt({ name: 'AES-GCM', iv: iv, additionalData: aad }, key, data);
    var opened = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: iv, additionalData: aad }, key, sealed);
    var t2 = performance.now();
    return 'Key from passphrase: ' + Math.round(t1 - t0) + ' ms. Encrypt and decrypt: ' + Math.round(t2 - t1) + ' ms, ' +
      (opened.byteLength === data.length ? 'round trip OK' : 'MISMATCH') + '. Built-in gzip: ' + gz + '.';
  },

  lock: null,
  toggleWakeLock: async function () {
    if (!('wakeLock' in navigator)) return 'Not supported on this phone.';
    if (this.lock) { await this.lock.release(); this.lock = null; return 'Off: the screen can sleep again.'; }
    var self = this;
    this.lock = await navigator.wakeLock.request('screen');
    this.lock.addEventListener('release', function () { self.lock = null; });
    return 'On: the screen should stay on. Leave the phone untouched past its auto-lock time to check.';
  },

  // Everything this page has loaded, in kilobytes as sent over the network (compressed).
  pageSizeKb: function () {
    var total = 0;
    performance.getEntriesByType('navigation').concat(performance.getEntriesByType('resource'))
      .forEach(function (e) { total += e.encodedBodySize || 0; });
    return Math.round(total / 1024);
  },

  // Offline: register the service worker, then put every file this page loaded into its cache,
  // so the very first visit is enough (the worker alone would only catch files on the next visit).
  makeOffline: function (cacheName) {
    if (!('serviceWorker' in navigator)) return;
    navigator.serviceWorker.register('sw.js').catch(function () {});
    window.addEventListener('load', function () {
      setTimeout(function () {
        var urls = [location.href.split('#')[0], 'manifest.webmanifest', 'icon-180.png', 'icon-512.png'].concat(
          performance.getEntriesByType('resource').map(function (e) { return e.name; })
            .filter(function (u) { return u.indexOf(location.origin) === 0; }));
        caches.open(cacheName).then(function (c) { return c.addAll(urls); }).catch(function () {});
      }, 1500);
    });
  }
};
