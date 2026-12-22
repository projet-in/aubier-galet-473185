/* Donbonbon TV v1.6.11 : cache de l'app uniquement, jamais des flux ni des identifiants.
   Réseau d'abord sans cache HTTP ; à l'activation d'une nouvelle version,
   les pages ouvertes sont rechargées pour quitter l'ancienne interface. */
const CACHE = "donbonbon-tv-v11";
const ASSETS = ["./", "index.html", "manifest.webmanifest", "icon.svg", "robots.txt"];
self.addEventListener("install", e => {
  e.waitUntil(caches.open(CACHE)
    .then(c => c.addAll(ASSETS.map(u => new Request(u, {cache: "reload"}))))
    .then(() => self.skipWaiting()));
});
self.addEventListener("activate", e => {
  e.waitUntil((async () => {
    const keys = await caches.keys();
    const hadOld = keys.some(k => k !== CACHE);
    await Promise.all(keys.filter(k => k !== CACHE).map(k => caches.delete(k)));
    await self.clients.claim();
    if (hadOld) {
      const clients = await self.clients.matchAll({type: "window"});
      await Promise.all(clients.map(c => c.navigate(c.url).catch(() => {})));
    }
  })());
});
self.addEventListener("fetch", e => {
  const url = new URL(e.request.url);
  if (e.request.method !== "GET" || url.origin !== location.origin) return;
  e.respondWith(fetch(e.request.url, {cache: "no-store", credentials: "same-origin"})
    .then(r => {
      if (r.ok) {
        const copy = r.clone();
        caches.open(CACHE).then(c => c.put(e.request, copy));
      }
      return r;
    })
    .catch(() => caches.match(e.request, {ignoreSearch: true})
      .then(m => m || caches.match("index.html", {ignoreSearch: true}))));
});
