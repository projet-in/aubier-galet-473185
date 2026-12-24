/* Donbonbon TV v1.6.45 (cache v50, correctif MAC Stalker, Adultes PIN source personnelle, navigation pendant chargement, menu en lecture, RAM honnête) : cache de l'app uniquement, jamais des flux ni des identifiants.
   Démarrage rapide : la page en cache s'affiche si le réseau met plus
   de 800 ms à répondre (mise à jour du cache en arrière-plan) ; si le
   réseau répond vite, la version fraîche est servie directement. */
const CACHE = "donbonbon-tv-v50";
const POSTER_CACHE = "donbonbon-posters-v2";
const POSTER_MAX = 400;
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
      hadOld = keys.some(k => k !== CACHE && k !== POSTER_CACHE);
      await Promise.all(keys.filter(k => k !== CACHE && k !== POSTER_CACHE)
        .map(k => caches.delete(k).catch(() => {})));
    } catch (err) {}
    await self.clients.claim().catch(() => {});
    /* 1.6.30/1.6.31 anti-boucle : pas de navigate() ici ; la page recharge
       une seule fois sur controllerchange (garde 60 s côté page). */
  })());
});
self.addEventListener("fetch", e => {
  const url = new URL(e.request.url);
  if (e.request.method !== "GET") return;
  /* Affiches (1.6.37) : cache persistant navigateur, cache-first
     borné (400, plus anciennes évincées), nouveau cache v2
     (l'ancien pouvait contenir des réponses d'erreur opaques).
     Jamais d'URL à identifiants/signature, jamais les flux ni
     le catalogue ; le paramètre _dbp (réessai anti-cache
     empoisonné côté page) contourne toujours ce cache. */
  if (url.origin !== location.origin) {
    const accept = e.request.headers.get("accept") || "";
    const isImage = e.request.destination === "image" ||
      accept.indexOf("image") >= 0;
    const sensitive = /[?&](username|password|user|pass|token|auth|key|api[_-]?key|mac|signature|sig|expires?|k|_dbp)=/i
      .test(url.search);
    if (isImage && !sensitive && typeof caches !== "undefined") {
      e.respondWith((async () => {
        try {
          const c = await caches.open(POSTER_CACHE);
          const hit = await c.match(e.request);
          if (hit) return hit;
          const r = await fetch(e.request);
          if (r && (r.ok || r.type === "opaque")) {
            c.put(e.request, r.clone()).then(async () => {
              const keys = await c.keys();
              if (keys.length > POSTER_MAX)
                await Promise.all(keys.slice(0, keys.length - POSTER_MAX)
                  .map(k => c.delete(k).catch(() => {})));
            }).catch(() => {});
          }
          return r;
        } catch (err) { return fetch(e.request); }
      })());
    }
    return;
  }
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
