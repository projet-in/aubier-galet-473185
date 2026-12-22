/* Donbonbon TV v1.6.12 : cache de l'app uniquement, jamais des flux ni des identifiants.
   Démarrage rapide : la page en cache s'affiche si le réseau met plus
   de 800 ms à répondre (mise à jour du cache en arrière-plan) ; si le
   réseau répond vite, la version fraîche est servie directement. */
const CACHE = "donbonbon-tv-v12";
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
  const network = fetch(e.request.url, {cache: "no-store", credentials: "same-origin"})
    .then(r => {
      if (r.ok) {
        const copy = r.clone();
        caches.open(CACHE).then(c => c.put(e.request, copy));
      }
      return r;
    });
  e.waitUntil(network.catch(() => {}));
  const isPage = e.request.mode === "navigate" ||
    url.pathname.endsWith("/") || url.pathname.endsWith("index.html");
  if (!isPage) {
    e.respondWith(caches.match(e.request, {ignoreSearch: true})
      .then(m => m || network));
    return;
  }
  e.respondWith((async () => {
    const cached = await caches.match(e.request, {ignoreSearch: true}) ||
      await caches.match("index.html", {ignoreSearch: true});
    if (!cached) return network;
    const fast = await Promise.race([
      network.then(r => r.ok ? r : null).catch(() => null),
      new Promise(res => setTimeout(() => res(null), 800))
    ]);
    return fast || cached;
  })());
});
