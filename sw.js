/* Donbonbon TV v1.6.29 : cache de l'app uniquement, jamais des flux ni des identifiants.
   Démarrage rapide : la page en cache s'affiche si le réseau met plus
   de 800 ms à répondre (mise à jour du cache en arrière-plan) ; si le
   réseau répond vite, la version fraîche est servie directement. */
const CACHE = "donbonbon-tv-v29";
const ASSETS = ["./", "index.html", "manifest.webmanifest", "icon.svg", "robots.txt"];
/* Cache absent/corrompu ou stockage refusé (1.6.13) : le service
   worker ne doit jamais empêcher la page de charger depuis le réseau. */
function cacheMatch(req) {
  if (typeof caches === "undefined") return Promise.resolve(null);
  return caches.match(req, {ignoreSearch: true}).catch(() => null);
}
self.addEventListener("install", e => {
  e.waitUntil((async () => {
    try {
      const c = await caches.open(CACHE);
      await Promise.all(ASSETS.map(u =>
        c.add(new Request(u, {cache: "reload"})).catch(() => {})));
    } catch (err) {}
    await self.skipWaiting().catch(() => {});
  })());
});
self.addEventListener("activate", e => {
  e.waitUntil((async () => {
    let hadOld = false;
    try {
      const keys = await caches.keys();
      hadOld = keys.some(k => k !== CACHE);
      await Promise.all(keys.filter(k => k !== CACHE)
        .map(k => caches.delete(k).catch(() => {})));
    } catch (err) {}
    await self.clients.claim().catch(() => {});
    if (hadOld) {
      const clients = await self.clients.matchAll({type: "window"});
      await Promise.all(clients.map(c => c.navigate(c.url).catch(() => {})));
    }
  })());
});
self.addEventListener("fetch", e => {
  const url = new URL(e.request.url);
  if (e.request.method !== "GET" || url.origin !== location.origin) return;
  const network = fetch(e.request.url, {cache: "no-store", credentials: "same-origin"})
    .then(r => {
      if (r.ok && typeof caches !== "undefined") {
        const copy = r.clone();
        caches.open(CACHE).then(c => c.put(e.request, copy)).catch(() => {});
      }
      return r;
    });
  e.waitUntil(network.catch(() => {}));
  const isPage = e.request.mode === "navigate" ||
    url.pathname.endsWith("/") || url.pathname.endsWith("index.html");
  if (!isPage) {
    e.respondWith(cacheMatch(e.request).then(m => m || network));
    return;
  }
  e.respondWith((async () => {
    const cached = await cacheMatch(e.request) ||
      await cacheMatch("index.html");
    if (!cached) return network;
    const fast = await Promise.race([
      network.then(r => r.ok ? r : null).catch(() => null),
      new Promise(res => setTimeout(() => res(null), 800))
    ]);
    return fast || cached;
  })());
});
