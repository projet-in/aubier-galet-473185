package be.donbonbon.tv;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;

/**
 * Client Stalker/Ministra (portail MAG par MAC, sans
 * identifiants) vers le portail choisi par l'utilisateur
 * uniquement. Session : handshake (cookie MAC + en-têtes
 * MAG) -> jeton Bearer, profil vérifié, puis catalogue.
 * La MAC n'est jamais journalisée.
 *
 * <p>Bornes : mêmes plafonds d'entrées que Xtream, pages
 * Films/Séries en parallèle borné (3) avec plafond de pages
 * et avertissement explicite si le portail pagine trop fin
 * pour tout charger. Lecture : {@code create_link} à la
 * demande seulement (les liens du portail expirent).
 */
public final class StalkerClient {

    static final int MAX_PAGES = 2000;
    static final int PARALLEL_PAGES = 3;
    private static final int MAX_SMALL_CHARS = 2_000_000;
    private static final int MAX_CHANNELS_CHARS = 64_000_000;
    private static final int MAX_EPG_CHARS = 64_000_000;

    private StalkerClient() {}

    private static final class Session {
        String loadPhp;
        String token;
        String mac;
        String portalKey;
    }

    private static Session cachedSession;

    /** Journal sanitisé (étape, type d'adresse, code HTTP,
     *  type d'erreur, durée — jamais MAC/URL/jeton). */
    private static volatile java.util.function.Consumer<String>
            journal;

    public static void setJournal(
            java.util.function.Consumer<String> consumer) {
        journal = consumer;
    }

    private static void log(String step, String detail) {
        java.util.function.Consumer<String> j = journal;
        if (j == null) return;
        try {
            j.accept(DiagnosticLog.sanitize(
                    "stalker etape=" + step + " " + detail));
        } catch (Throwable ignored) {}
    }

    /** Type d'adresse candidate, sans hôte ni chemin complet. */
    private static String candidateKind(String loadPhp) {
        String u = loadPhp.toLowerCase(java.util.Locale.ROOT);
        if (u.endsWith("/stalker_portal/server/load.php")) {
            return "stalker_portal-load";
        }
        if (u.endsWith("/server/load.php")) return "server-load";
        if (u.endsWith("/portal.php")) return "portal-php";
        if (u.endsWith("/load.php")) return "load-php";
        return "autre";
    }

    private static String portalKey(Source s) {
        return s.id + "|" + s.server + "|"
                + StalkerProtocol.normalizeMac(s.mac);
    }

    private static synchronized Session session(Source s) {
        if (cachedSession != null
                && cachedSession.portalKey.equals(portalKey(s))) {
            return cachedSession;
        }
        return null;
    }

    private static synchronized void cacheSession(Session session) {
        cachedSession = session;
    }

    private static synchronized void dropSession(Source s) {
        if (cachedSession != null
                && cachedSession.portalKey.equals(portalKey(s))) {
            cachedSession = null;
        }
    }

    /**
     * Étape 1 : handshake + profil. Essaie les adresses
     * load.php candidates de l'adresse saisie ; seule une
     * réponse Stalker avec jeton + profil actif réussit.
     * Portail non standard et MAC refusée = messages
     * distincts, jamais réessayés en boucle.
     */
    public static SourceConnection.Info authenticate(
            Source s, CatalogFetch.LiveProgress live,
            BooleanSupplier cancelled) throws Exception {
        long started = System.currentTimeMillis();
        String mac = StalkerProtocol.normalizeMac(s.mac);
        if (mac.isEmpty()) {
            throw new SourceConnection.Failure(
                    SourceConnection.Category.REFUSED,
                    "Adresse MAC manquante ou invalide pour "
                            + "cette source Stalker. Modifie la "
                            + "source et saisis la MAC activée "
                            + "par ton fournisseur "
                            + "(ex. 00:1A:79:12:34:56).",
                    -1, 0, 1);
        }
        java.util.List<String> queue = new ArrayList<>(
                StalkerProtocol.loadPhpCandidates(s.server));
        if (queue.isEmpty()) {
            throw failure(StalkerProtocol.nonStandard(), started);
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        StalkerProtocol.ProtocolException lastProtocol = null;
        Exception lastNetwork = null;
        int candidateIndex = 0;
        while (!queue.isEmpty()) {
            String loadPhp = queue.remove(0);
            if (!seen.add(loadPhp)) continue;
            candidateIndex++;
            checkCancelled(cancelled);
            if (System.currentTimeMillis() - started
                    >= LoadWatchdog.CONNECTION_MS) {
                log("handshake", "resultat=delai-global"
                        + " duree_ms="
                        + (System.currentTimeMillis() - started));
                break;
            }
            if (live != null) {
                live.beginStage("connexion au portail (MAC)",
                        Math.min(candidateIndex, 4), 4);
            }
            // Deux variantes handshake, séquentielles :
            // A canonique token vide ; B jeton client +
            // prehash sha1 (panneaux qui l'exigent).
            for (int variant = 0; variant < 2; variant++) {
                checkCancelled(cancelled);
                String clientToken = variant == 0 ? ""
                        : StalkerProtocol.clientToken();
                String prehash = variant == 0 ? ""
                        : StalkerProtocol.sha1Hex(clientToken);
                long stepStart = System.currentTimeMillis();
                String[] redirectedTo = new String[1];
                try {
                    Net.TextResult handshake =
                            Net.getTextWithHeadersResult(
                                    StalkerProtocol.handshakeUrl(
                                            loadPhp, clientToken,
                                            prehash),
                                    MAX_SMALL_CHARS,
                                    2_500, 5_000,
                                    StalkerProtocol.headers(mac,
                                            "", loadPhp));
                    redirectedTo[0] = handshake.finalUrl;
                    String token = StalkerProtocol
                            .handshakeToken(handshake.text);
                    log("handshake", "adresse="
                            + candidateKind(loadPhp)
                            + " variante=" + (variant == 0
                                    ? "standard" : "prehash")
                            + " http=" + handshake.statusCode
                            + " resultat=jeton duree_ms="
                            + (System.currentTimeMillis()
                                    - stepStart));
                    Net.TextResult profileJson =
                            Net.getTextWithHeadersResult(
                                    StalkerProtocol.profileUrl(
                                            loadPhp, mac),
                                    MAX_SMALL_CHARS,
                                    2_500, 5_000,
                                    StalkerProtocol.headers(mac,
                                            token, loadPhp));
                    StalkerProtocol.Profile profile =
                            StalkerProtocol.parseProfile(
                                    profileJson.text);
                    log("profil", "adresse="
                            + candidateKind(loadPhp)
                            + " http=" + profileJson.statusCode
                            + " resultat=actif duree_ms="
                            + (System.currentTimeMillis()
                                    - stepStart));
                    Session session = new Session();
                    session.loadPhp = loadPhp;
                    session.token = token;
                    session.mac = mac;
                    session.portalKey = portalKey(s);
                    cacheSession(session);
                    String detail = "portail Stalker, MAC activée"
                            + (profile.name.isEmpty() ? ""
                                    : " (" + profile.name + ")");
                    return new SourceConnection.Info(
                            detail, profile.expiresAtMs);
                } catch (StalkerProtocol.ProtocolException e) {
                    lastProtocol = e;
                    log(variant == 0 ? "handshake" : "handshake-b",
                            "adresse=" + candidateKind(loadPhp)
                                    + " erreur=" + e.kind
                                    + " duree_ms="
                                    + (System.currentTimeMillis()
                                            - stepStart));
                    // Profil atteint et refusé (MAC/login) :
                    // autre variante/adresse inutile. Un refus
                    // au handshake peut venir du prehash
                    // manquant : variante B essayée d'abord.
                    if (e.kind == StalkerProtocol.ErrorKind
                            .LOGIN_REQUIRED) {
                        throw failure(e, started);
                    }
                    // Redirection vers un autre hôte : les
                    // en-têtes MAC/jeton n'y ont pas été
                    // transmis (sécurité Net). Réessayer en
                    // direct sur l'adresse cible du portail
                    // choisi par l'utilisateur, une fois.
                    String target = redirectedLoadPhp(
                            loadPhp, redirectedTo[0]);
                    if (!target.isEmpty()
                            && !seen.contains(target)
                            && !queue.contains(target)) {
                        log("handshake",
                                "resultat=redirection-autre-hote");
                        queue.add(0, target);
                        lastProtocol = null;
                        break;
                    }
                } catch (Net.HttpException e) {
                    lastNetwork = e;
                    log("handshake", "adresse="
                            + candidateKind(loadPhp)
                            + " http=" + e.code
                            + " duree_ms="
                            + (System.currentTimeMillis()
                                    - stepStart));
                } catch (Exception e) {
                    lastNetwork = e;
                    log("handshake", "adresse="
                            + candidateKind(loadPhp)
                            + " erreur=reseau duree_ms="
                            + (System.currentTimeMillis()
                                    - stepStart));
                }
            }
            // MAC refusée sur les deux variantes d'une adresse
            // qui répond comme un portail : ne pas marteler
            // les autres adresses (1 connexion, compteurs
            // anti-abus fournisseur).
            if (lastProtocol != null && lastProtocol.kind
                    == StalkerProtocol.ErrorKind.MAC_REFUSED) {
                throw failure(lastProtocol, started);
            }
        }
        if (lastProtocol != null) throw failure(lastProtocol, started);
        if (lastNetwork instanceof Net.HttpException) {
            int code = ((Net.HttpException) lastNetwork).code;
            if (code == 403) {
                throw new SourceConnection.Failure(
                        SourceConnection.Category.REFUSED,
                        "Le portail refuse l'accès (HTTP 403) : "
                                + "protection anti-robot/pare-feu "
                                + "ou adresse réservée. Vérifie "
                                + "l'adresse exacte fournie "
                                + "(http, port, /c/) ; si "
                                + "MyTVOnline passe avec la même "
                                + "adresse, signale-le avec le "
                                + "journal de connexion.",
                        code,
                        System.currentTimeMillis() - started, 1);
            }
            if (code == 404 || code == 405) {
                throw failure(StalkerProtocol.nonStandard(), started);
            }
        }
        throw new SourceConnection.Failure(
                SourceConnection.Category.UNREACHABLE,
                "Portail Stalker injoignable : pas de réponse du "
                        + "serveur. Vérifie l'adresse du portail "
                        + "(http, port, /c/) et ta connexion, "
                        + "puis réessaie.",
                -1, System.currentTimeMillis() - started, 1);
    }

    /** Adresse load.php cible d'une redirection inter-hôte,
     *  ou "" si même hôte/absente. */
    private static String redirectedLoadPhp(String from,
                                            String finalUrl) {
        if (finalUrl == null || finalUrl.isEmpty()) return "";
        try {
            java.net.URL a = new java.net.URL(from);
            java.net.URL b = new java.net.URL(finalUrl);
            if (a.getHost().equalsIgnoreCase(b.getHost())) {
                return "";
            }
            String path = b.getPath();
            if (path == null || !path.endsWith(".php")) return "";
            return b.getProtocol() + "://" + b.getAuthority()
                    + path;
        } catch (Exception e) {
            return "";
        }
    }

    private static SourceConnection.Failure failure(
            StalkerProtocol.ProtocolException e, long started) {
        SourceConnection.Category category =
                e.kind == StalkerProtocol.ErrorKind.NON_STANDARD
                        ? SourceConnection.Category.INVALID
                        : SourceConnection.Category.REFUSED;
        return new SourceConnection.Failure(category,
                e.getMessage(), -1,
                System.currentTimeMillis() - started, 1);
    }

    private static Session requireSession(Source s,
                                          BooleanSupplier cancelled)
            throws Exception {
        Session session = session(s);
        if (session == null) {
            authenticate(s, null, cancelled);
            session = session(s);
        }
        return session;
    }

    private static String get(Source s, Session session, String url,
                              int maxChars) throws Exception {
        return get(s, session, url, maxChars, true);
    }

    /** Requête catalogue/lecture ; jeton invalidé (autre
     *  appareil, redémarrage portail) = une seule
     *  reconnexion séquentielle puis un seul réessai.
     *  L'URL est reconstruite sur la nouvelle session si
     *  l'adresse load.php retenue a changé. */
    private static String get(Source s, Session session, String url,
                              int maxChars, boolean retryAuth)
            throws Exception {
        try {
            Net.TextResult r = Net.getTextWithHeadersResult(url,
                    maxChars,
                    CatalogFetch.CONNECT_TIMEOUT_MS,
                    CatalogFetch.READ_TIMEOUT_LARGE_MS,
                    StalkerProtocol.headers(session.mac,
                            session.token, session.loadPhp));
            if (StalkerProtocol.isAuthFailureBody(r.text)) {
                throw StalkerProtocol.macRefused();
            }
            return r.text;
        } catch (StalkerProtocol.ProtocolException e) {
            if (!retryAuth || e.kind
                    != StalkerProtocol.ErrorKind.MAC_REFUSED) {
                throw e;
            }
            return reauthAndRetry(s, session, url, maxChars);
        } catch (Net.HttpException e) {
            if (!retryAuth || (e.code != 401 && e.code != 403)) {
                throw e;
            }
            return reauthAndRetry(s, session, url, maxChars);
        }
    }

    private static String reauthAndRetry(Source s, Session old,
                                         String url, int maxChars)
            throws Exception {
        log("reconnexion", "raison=jeton-invalide");
        dropSession(s);
        authenticate(s, null, null);
        Session fresh = session(s);
        if (fresh == null) throw StalkerProtocol.macRefused();
        String retryUrl = url;
        if (!fresh.loadPhp.equals(old.loadPhp)
                && url.startsWith(old.loadPhp)) {
            retryUrl = fresh.loadPhp
                    + url.substring(old.loadPhp.length());
        }
        return get(s, fresh, retryUrl, maxChars, false);
    }

    /** Catalogue complet : Direct + Films + Séries.
     *  Sections indépendantes en parallèle borné adaptatif
     *  (1.6.29 : 1 sur boîtier faible avec ancien catalogue,
     *  jusqu'à 3 sinon ; pages Films/Séries bornées en plus).
     *  Échec Films/Séries = section signalée incomplète,
     *  Direct conservé (même contrat que Xtream). */
    public static XtreamClient.Result loadCatalog(
            Source s, CatalogFetch.LiveProgress liveDirect,
            CatalogFetch.LiveProgress liveFilms,
            CatalogFetch.LiveProgress liveSeries,
            BooleanSupplier cancelled, int parallelism)
            throws Exception {
        return loadCatalog(s, liveDirect, liveFilms, liveSeries,
                cancelled, parallelism, null);
    }

    public static XtreamClient.Result loadCatalog(
            Source s, CatalogFetch.LiveProgress liveDirect,
            CatalogFetch.LiveProgress liveFilms,
            CatalogFetch.LiveProgress liveSeries,
            BooleanSupplier cancelled, int parallelism,
            XtreamClient.SectionCallback sectionCallback)
            throws Exception {
        // 1.6.33 : tout le catalogue portail sous le verrou
        // fournisseur global (aucune requête parallèle).
        return CatalogFetch.runExclusive(cancelled, () ->
                loadCatalogLocked(s, liveDirect, liveFilms,
                        liveSeries, cancelled, parallelism,
                        sectionCallback));
    }

    private static XtreamClient.Result loadCatalogLocked(
            Source s, CatalogFetch.LiveProgress liveDirect,
            CatalogFetch.LiveProgress liveFilms,
            CatalogFetch.LiveProgress liveSeries,
            BooleanSupplier cancelled, int parallelism,
            XtreamClient.SectionCallback sectionCallback)
            throws Exception {
        Session session = requireSession(s, cancelled);
        String origin = StalkerProtocol.originOf(session.loadPhp);
        XtreamClient.Result result = new XtreamClient.Result();
        // 1.6.33 : séquentiel strict toujours (1 connexion).
        int sections = 1;
        // 1.6.31 : séquentiel simple = aussi pages et genres
        // en séquentiel (avant, genres + pages partaient en
        // parallèle même avec parallelism=1, concurrence
        // cachée vers un portail à 1 connexion).
        final boolean sequential = sections == 1;
        ExecutorService pool = Executors.newFixedThreadPool(sections);
        try {
            Future<?> liveFuture = pool.submit(() -> {
                loadLive(s, session, origin, liveDirect, result,
                        sequential);
                return null;
            });
            Future<?> filmsFuture = pool.submit(() -> {
                loadSection(s, session, origin, "vod", liveFilms,
                        cancelled, result, true, sequential);
                return null;
            });
            Future<?> seriesFuture = pool.submit(() -> {
                loadSection(s, session, origin, "series",
                        liveSeries, cancelled, result, false,
                        sequential);
                return null;
            });
            // 1.6.32 : aucune section fatale aux autres,
            // callback dès chaque section connue (Direct
            // d'abord), comme Xtream.
            try {
                liveFuture.get();
                result.liveComplete = true;
            } catch (Exception e) {
                Throwable cause = e.getCause();
                if (cause instanceof CatalogFetch
                        .CancelledException) {
                    throw (CatalogFetch.CancelledException) cause;
                }
                result.liveError = "Direct non chargé depuis le "
                        + "portail Stalker ; les autres sections "
                        + "et le cache restent utilisables.";
            }
            notifySection(sectionCallback, "Direct", result);
            filmsFuture.get();
            notifySection(sectionCallback, "Films", result);
            seriesFuture.get();
            notifySection(sectionCallback, "Séries", result);
        } finally {
            pool.shutdownNow();
        }
        return result;
    }

    private static void notifySection(
            XtreamClient.SectionCallback callback, String section,
            XtreamClient.Result result) {
        if (callback == null) return;
        try {
            callback.onSection(section, result);
        } catch (Throwable ignored) {
        }
    }

    private static void loadLive(Source s, Session session,
                                 String origin,
                                 CatalogFetch.LiveProgress live,
                                 XtreamClient.Result result,
                                 boolean sequential)
            throws Exception {
        if (live != null) {
            live.beginStage("chaînes du portail", 1, 1);
        }
        // Genres (petit) en parallèle des chaînes (gros) :
        // les noms de catégories sont assignés après jonction.
        final LinkedHashMap<String, String>[] genresHolder =
                new LinkedHashMap[1];
        Thread genresThread = new Thread(() -> {
            try {
                genresHolder[0] = StalkerProtocol.parseGenres(
                        get(s, session,
                                StalkerProtocol.genresUrl(
                                        session.loadPhp),
                                MAX_SMALL_CHARS));
            } catch (Exception ignored) {
                genresHolder[0] = new LinkedHashMap<>();
            }
        }, "donbonbon-stalker-genres");
        genresThread.setDaemon(true);
        if (sequential) {
            // Genres d'abord, chaînes ensuite : une seule
            // requête à la fois vers le portail.
            genresThread.run();
        } else {
            genresThread.start();
        }
        List<Channel> channels;
        try {
            channels = StalkerProtocol.parseChannels(
                    get(s, session,
                            StalkerProtocol.allChannelsUrl(
                                    session.loadPhp),
                            MAX_CHANNELS_CHARS),
                    null, s.id, origin);
        } catch (StalkerProtocol.ProtocolException e) {
            channels = new ArrayList<>();
            log("chaines", "get_all_channels=refuse"
                    + " erreur=" + e.kind);
        }
        if (channels.isEmpty()) {
            // Certains portails désactivent get_all_channels :
            // repli get_ordered_list type=itv paginé,
            // séquentiel (1 connexion).
            log("chaines", "repli=get_ordered_list-itv");
            LinkedHashMap<String, String> knownGenres =
                    genresHolder[0] == null
                            ? new LinkedHashMap<>()
                            : genresHolder[0];
            channels = loadOrderedList(s, session, origin,
                    "itv", knownGenres, live, null,
                    XtreamClient.MAX_LIVE, result, true);
        }
        if (!sequential) genresThread.join(10_000);
        LinkedHashMap<String, String> genres =
                genresHolder[0] == null ? new LinkedHashMap<>()
                        : genresHolder[0];
        for (Channel c : channels) {
            String genre = genres.get(c.categoryId);
            if (genre != null && !genre.isEmpty()) c.group = genre;
        }
        result.liveCategories = genres;
        result.live = channels;
        if (result.live.size() > XtreamClient.MAX_LIVE) {
            result.live = new ArrayList<>(result.live.subList(
                    0, XtreamClient.MAX_LIVE));
            result.warning = "Chaînes limitées aux "
                    + XtreamClient.MAX_LIVE + " premières.";
        }
        if (live != null) live.setItems(result.live.size());
    }

    private static void loadSection(
            Source s, Session session, String origin, String type,
            CatalogFetch.LiveProgress live,
            BooleanSupplier cancelled,
            XtreamClient.Result result, boolean films,
            boolean sequential)
            throws CatalogFetch.CancelledException {
        String label = films ? "Films" : "Séries";
        try {
            if (live != null) {
                live.beginStage(label.toLowerCase(
                        java.util.Locale.ROOT) + " du portail", 1, 1);
            }
            LinkedHashMap<String, String> categories =
                    new LinkedHashMap<>();
            try {
                categories = StalkerProtocol.parseCategories(
                        get(s, session,
                                StalkerProtocol.categoriesUrl(
                                        session.loadPhp, type),
                                MAX_SMALL_CHARS));
            } catch (Exception ignored) {
                // Catégories optionnelles.
            }
            int cap = films ? XtreamClient.MAX_VOD
                    : XtreamClient.MAX_SERIES;
            List<Channel> items = loadOrderedList(s, session,
                    origin, type, categories, live, cancelled,
                    cap, result, sequential);
            if (films) {
                result.vod = items;
                result.vodCategories = categories;
                result.vodComplete = true;
            } else {
                result.series = items;
                result.seriesCategories = categories;
                result.seriesComplete = true;
            }
            if (live != null) live.setItems(items.size());
        } catch (CatalogFetch.CancelledException e) {
            throw e;
        } catch (Exception e) {
            String error = label + " non chargés depuis le "
                    + "portail Stalker ("
                    + (e.getMessage() == null
                            ? "erreur portail" : e.getMessage())
                    + "). Direct reste utilisable.";
            if (films) {
                result.vodComplete = false;
                result.vodError = error;
            } else {
                result.seriesComplete = false;
                result.seriesError = error;
            }
        }
    }

    /** Pages get_ordered_list : première page pour connaître
     *  total/taille de page, suite en parallèle borné. */
    private static List<Channel> loadOrderedList(
            Source s, Session session, String origin, String type,
            Map<String, String> categories,
            CatalogFetch.LiveProgress live,
            BooleanSupplier cancelled, int cap,
            XtreamClient.Result result, boolean sequential)
            throws Exception {
        checkCancelled(cancelled);
        StalkerProtocol.VodPage first = StalkerProtocol.parseVodPage(
                get(s, session,
                        StalkerProtocol.orderedListUrl(
                                session.loadPhp, type, "*", 1),
                        MAX_SMALL_CHARS),
                categories, s.id, origin, type);
        List<Channel> items = new ArrayList<>(first.items);
        int pageSize = first.maxPageItems > 0
                ? first.maxPageItems : first.items.size();
        int total = first.totalItems;
        if (pageSize <= 0 || first.items.isEmpty()
                || (total >= 0 && items.size() >= total)) {
            return trim(items, cap);
        }
        int pages = total > 0
                ? (total + pageSize - 1) / pageSize
                : MAX_PAGES;
        boolean truncated = pages > MAX_PAGES;
        pages = Math.min(pages, MAX_PAGES);
        ExecutorService pool = Executors.newFixedThreadPool(
                sequential ? 1 : PARALLEL_PAGES);
        try {
            List<Future<StalkerProtocol.VodPage>> futures =
                    new ArrayList<>();
            for (int page = 2; page <= pages; page++) {
                final int p = page;
                futures.add(pool.submit(() -> {
                    // Un seul réessai sur échec transitoire
                    // (réseau/5xx), jamais de tempête de requêtes.
                    Exception last = null;
                    int maxAttempts = sequential ? 1 : 2;
                    for (int attempt = 0; attempt < maxAttempts; attempt++) {
                        try {
                            return StalkerProtocol.parseVodPage(
                                    get(s, session,
                                            StalkerProtocol
                                                    .orderedListUrl(
                                                            session.loadPhp,
                                                            type, "*", p),
                                            MAX_SMALL_CHARS),
                                    categories, s.id, origin, type);
                        } catch (StalkerProtocol
                                .ProtocolException e) {
                            throw e;
                        } catch (Exception e) {
                            last = e;
                            if (attempt == 0) {
                                Thread.sleep(300);
                            }
                        }
                    }
                    throw last;
                }));
            }
            for (Future<StalkerProtocol.VodPage> future : futures) {
                checkCancelled(cancelled);
                StalkerProtocol.VodPage page;
                try {
                    page = future.get();
                } catch (Exception e) {
                    // Page en échec : catalogue partiel signalé,
                    // pas d'échec total de la section.
                    truncated = true;
                    continue;
                }
                if (page.items.isEmpty()) break;
                items.addAll(page.items);
                if (live != null) live.setItems(items.size());
                if (items.size() >= cap) break;
            }
        } finally {
            pool.shutdownNow();
        }
        if (truncated || (total > 0 && items.size() < total)) {
            String note = ("vod".equals(type) ? "Films"
                    : "itv".equals(type) ? "Chaînes" : "Séries")
                    + " partiels : " + items.size()
                    + (total > 0 ? " / " + total : "")
                    + " chargés (pagination du portail).";
            result.warning = result.warning == null
                    || result.warning.isEmpty()
                    ? note : result.warning + " " + note;
        }
        return trim(items, cap);
    }

    private static List<Channel> trim(List<Channel> items, int cap) {
        return items.size() <= cap ? items
                : new ArrayList<>(items.subList(0, cap));
    }

    /** create_link en cours, dédoublonnés par contenu :
     *  aperçu + lecture du même élément = une seule requête. */
    private static final java.util.concurrent.ConcurrentHashMap<
            String, Future<String>> LINK_IN_FLIGHT =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final ExecutorService LINK_POOL =
            Executors.newCachedThreadPool(runnable -> {
                Thread t = new Thread(runnable,
                        "donbonbon-stalker-link");
                t.setDaemon(true);
                return t;
            });

    public static String createLink(Source s, Channel channel)
            throws Exception {
        String key = s.id + "|" + channel.stalkerType + "|"
                + channel.stalkerCmd + "|"
                + channel.episodeNumber;
        Future<String> future = LINK_IN_FLIGHT.computeIfAbsent(
                key, k -> LINK_POOL.submit(
                        () -> createLinkDeduped(s, channel)));
        try {
            return future.get();
        } catch (Exception e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) {
                throw (Exception) cause;
            }
            throw e;
        } finally {
            LINK_IN_FLIGHT.remove(key, future);
        }
    }

    /** Lien de lecture final via create_link (à la demande).
     *  Jeton expiré/refusé : une reconnexion puis un essai. */
    private static String createLinkDeduped(Source s,
                                            Channel channel)
            throws Exception {
        // 1.6.33 : create_link sous le verrou fournisseur global.
        return CatalogFetch.runExclusive(null,
                () -> createLinkLocked(s, channel));
    }

    private static String createLinkLocked(Source s,
                                            Channel channel)
            throws Exception {
        Session session = requireSession(s, null);
        try {
            return createLinkOnce(s, session, channel);
        } catch (StalkerProtocol.ProtocolException e) {
            if (e.kind != StalkerProtocol.ErrorKind.LINK_REFUSED) {
                throw e;
            }
            // Lien refusé : jeton peut-être périmé, une
            // reconnexion puis un essai (séquentiel).
            log("create-link", "resultat=refuse-reconnexion");
            dropSession(s);
            authenticate(s, null, null);
            return createLinkOnce(s, session(s), channel);
        }
    }

    private static String createLinkOnce(Source s, Session session,
                                         Channel channel)
            throws Exception {
        String type = channel.stalkerType == null
                || channel.stalkerType.isEmpty()
                ? "itv" : channel.stalkerType;
        int series = channel.episodeNumber > 0
                && channel.series ? channel.episodeNumber : 0;
        String json = get(s, session,
                StalkerProtocol.createLinkUrl(session.loadPhp, type,
                        channel.stalkerCmd, series),
                MAX_SMALL_CHARS);
        return StalkerProtocol.parseCreateLink(json);
    }

    /** EPG du portail (get_epg_info), si fourni. */
    public static Epg loadEpg(Source s) throws Exception {
        return CatalogFetch.runExclusive(null, () -> loadEpgLocked(s));
    }

    private static Epg loadEpgLocked(Source s) throws Exception {
        Session session = requireSession(s, null);
        String json = get(s, session,
                StalkerProtocol.epgUrl(session.loadPhp, 24),
                MAX_EPG_CHARS);
        return Epg.fromProgrammes(
                StalkerProtocol.parseEpg(json),
                System.currentTimeMillis());
    }

    private static void checkCancelled(BooleanSupplier cancelled)
            throws CatalogFetch.CancelledException {
        if (cancelled != null && cancelled.getAsBoolean()) {
            throw new CatalogFetch.CancelledException();
        }
    }
}
