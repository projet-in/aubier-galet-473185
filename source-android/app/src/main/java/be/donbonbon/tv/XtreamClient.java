package be.donbonbon.tv;

import android.util.JsonReader;
import android.util.JsonToken;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;

/**
 * Client Xtream Codes (player_api.php) vers le serveur choisi par
 * l'utilisateur uniquement. Les identifiants ne sont ni affichés ni journalisés.
 *
 * <p>Correctif 1.0.1 : les catalogues (chaînes live, films) sont lus en
 * <b>flux JSON</b> objet par objet ({@link JsonReader}), sans charger la
 * réponse entière en mémoire ni construire un JSONArray géant. Bornes
 * explicites sur le nombre d'entrées conservées et la longueur des champs ;
 * au-delà, le chargement s'arrête proprement et {@link Result#warning}
 * explique la troncature au lieu de planter. Seule la petite réponse
 * d'authentification est lue en texte, avec borne dure.
 */
public final class XtreamClient {

    /** Plafonds d'entrées conservées par catalogue. */
    public static final int MAX_LIVE = 40_000;
    public static final int MAX_VOD = 60_000;
    public static final int MAX_CATEGORIES = 10_000;
    public static final int MAX_SERIES = 20_000;
    public static final int MAX_EPISODES = 2_000;
    public static final int MAX_REPLAY_ITEMS = 500;
    private static final int MAX_NAME_CHARS = 300;
    private static final int MAX_LOGO_CHARS = 2048;
    private static final int MAX_ID_CHARS = 200;
    /** Plafond dur sur le volume lu par catalogue (après décompression). */
    private static final long MAX_CATALOG_BYTES = 256L * 1024 * 1024;

    private XtreamClient() {}

    public static class Result {
        public List<Channel> live = new ArrayList<>();
        public List<Channel> vod = new ArrayList<>();
        /** Séries du chargement complet parallèle (1.6.12). */
        public List<Channel> series = new ArrayList<>();
        /** Films/Séries complets ? Sinon l'appelant garde son
         *  repli et le réessai à l'ouverture de l'onglet. */
        public boolean vodComplete = false;
        public boolean seriesComplete = false;
        /** Direct complet ? (1.6.32 : un échec chaînes ne
         *  détruit plus Films/Séries déjà chargés.) */
        public boolean liveComplete = false;
        /** Détail sanitisé d'échec par section, ou "". */
        public String liveError = "";
        public String vodError = "";
        public String seriesError = "";
        /** Catégories (id -> nom), chargées d'emblée car légères. */
        public Map<String, String> liveCategories = new HashMap<>();
        public Map<String, String> vodCategories = new HashMap<>();
        public Map<String, String> seriesCategories = new HashMap<>();
        /** Avertissement non fatal à montrer (troncature…), ou "". */
        public String warning = "";
    }

    /** Section terminée (réussie ou en échec signalé dans le
     *  résultat partiel), appelée dès qu'elle est connue —
     *  Direct d'abord — sans attendre les autres sections
     *  (1.6.32). L'appelant applique/cache cette seule
     *  section et débloque l'interface si elle est utilisable. */
    public interface SectionCallback {
        void onSection(String section, Result partial);
    }

    /** Un programme passé proposé en replay par le fournisseur. */
    public static class ReplayItem {
        public String title = "";
        public long startMs = 0;
        public long stopMs = 0;
    }

    public static Result load(Source s) throws Exception {
        return load(s, null, null, null);
    }

    /**
     * Chargement Direct Xtream en séquence stricte (1.6.10 /
     * 1.7.7) : étape 1 connexion vérifiée
     * ({@link #authenticate}), étape 2 catalogue seulement si
     * elle réussit. Échec de connexion =
     * {@link SourceConnection.Failure} distincte, aucune requête
     * catalogue lancée.
     */
    public static Result load(Source s, CatalogFetch.LiveProgress live,
                              BooleanSupplier cancelled,
                              CatalogFetch.Listener listener)
            throws Exception {
        authenticate(s, live, cancelled, listener);
        return loadCatalog(s, live, cancelled, listener);
    }

    /**
     * Étape 1 : GET player_api.php sans action, validation
     * user_info.auth=1, statut et exp_date si fournis. Délais
     * courts, date limite par essai, réessais seulement pour les
     * échecs transitoires ; refus/expiration/désactivation sont
     * immédiats et distincts, jamais réessayés.
     */
    public static SourceConnection.Info authenticate(
            Source s, CatalogFetch.LiveProgress live,
            BooleanSupplier cancelled,
            CatalogFetch.Listener listener) throws Exception {
        return authenticate(s, live, cancelled, listener,
                CatalogFetch.MAX_ATTEMPTS_CONNECTION);
    }

    /** maxAttempts=1 : mode secours connexion directe
     *  (1.6.31), un seul essai, échec clair immédiat. */
    public static SourceConnection.Info authenticate(
            Source s, CatalogFetch.LiveProgress live,
            BooleanSupplier cancelled,
            CatalogFetch.Listener listener,
            int maxAttempts) throws Exception {
        long started = System.currentTimeMillis();
        try {
            return CatalogFetch.withRetry("Connexion",
                    "connexion à la source",
                    Math.max(1, maxAttempts), live,
                    cancelled, listener,
                    started + LoadWatchdog.CONNECTION_MS,
                    (attempt, max) -> {
                        if (live != null) {
                            live.beginStage("connexion à la source",
                                    attempt, max);
                        }
                        String authJson = Net.getText(
                                XtreamUrls.apiUrl(s.server,
                                        s.username, s.password, ""),
                                200_000,
                                CatalogFetch.CONNECT_TIMEOUT_MS,
                                CatalogFetch.READ_TIMEOUT_MS, live,
                                Math.min(System.currentTimeMillis()
                                        + CatalogFetch.DEADLINE_SMALL_MS,
                                        started
                                                + LoadWatchdog.CONNECTION_MS));
                        JSONObject auth;
                        try {
                            auth = new JSONObject(authJson);
                        } catch (Exception parseError) {
                            throw new SourceConnection.Failure(
                                    SourceConnection.Category.INVALID,
                                    "Connexion à la source "
                                            + "impossible : le serveur "
                                            + "a répondu, mais pas "
                                            + "comme un serveur Xtream "
                                            + "(réponse illisible). "
                                            + "Vérifie l'adresse de la "
                                            + "source.",
                                    -1, 0, attempt);
                        }
                        JSONObject userInfo =
                                auth.optJSONObject("user_info");
                        boolean hasCredentials = s.useCredentials
                                || XtreamUrls.hasEmbeddedCredentials(
                                        s.server);
                        return SourceConnection.validateXtream(
                                userInfo != null,
                                userInfo == null ? ""
                                        : userInfo.optString("auth", ""),
                                userInfo == null ? ""
                                        : userInfo.optString("status",
                                                ""),
                                userInfo == null ? ""
                                        : userInfo.optString("exp_date",
                                                ""),
                                System.currentTimeMillis(),
                                hasCredentials);
                    });
        } catch (CatalogFetch.CancelledException
                | SourceConnection.Failure e) {
            throw e;
        } catch (CatalogFetch.FailureException e) {
            // Échec transitoire épuisé ou HTTP : message de
            // connexion distinct, pas un échec catalogue.
            throw SourceConnection.fromThrowable("le serveur Xtream",
                    e.getCause() == null ? e : e.getCause(),
                    System.currentTimeMillis() - started, e.attempts);
        }
    }

    /** Requêtes catalogue simultanées après auth (1.6.12) :
     *  pool borné pensé boîtier 2 Go (Formuler) — assez pour
     *  masquer la latence/génération du panneau, sans ouvrir
     *  6 flux JSON géants d'un coup ni saturer le fournisseur. */
    static final int PARALLEL_REQUESTS = 4;

    /**
     * Étape 2 : catalogue complet Xtream, à n'appeler qu'après
     * {@link #authenticate} réussi (séquence connexion d'abord
     * inchangée). Depuis 1.6.12, les 6 requêtes (Direct/Films/
     * Séries + leurs catégories) partent en parallèle borné
     * ({@link #PARALLEL_REQUESTS}) au lieu de 6 allers-retours
     * séquentiels derrière l'écran bloquant : le temps total
     * devient celui de la section la plus lente, pas la somme.
     * Les noms de catégories sont assignés après jonction, donc
     * les flux n'attendent pas leurs catégories. Direct (flux +
     * catégories) reste fatal ; Films/Séries en échec sont
     * signalés ({@link Result#vodError}) sans bloquer le Direct,
     * catégories Films/Séries best-effort comme avant.
     */
    public static Result loadCatalog(Source s,
                              CatalogFetch.LiveProgress live,
                              BooleanSupplier cancelled,
                              CatalogFetch.Listener listener)
            throws Exception {
        return loadCatalog(s, live, null, null, cancelled, listener);
    }

    /** Comme ci-dessus, progression vivante par section. */
    public static Result loadCatalog(Source s,
                              CatalogFetch.LiveProgress liveProgress,
                              CatalogFetch.LiveProgress filmsProgress,
                              CatalogFetch.LiveProgress seriesProgress,
                              BooleanSupplier cancelled,
                              CatalogFetch.Listener listener)
            throws Exception {
        return loadCatalog(s, liveProgress, filmsProgress,
                seriesProgress, cancelled, listener,
                PARALLEL_REQUESTS);
    }

    /** parallelism=1 : séquentiel strict (smartphone 1.6.13,
     *  comportement 1.6.10, pic mémoire minimal). */
    public static Result loadCatalog(Source s,
                              CatalogFetch.LiveProgress liveProgress,
                              CatalogFetch.LiveProgress filmsProgress,
                              CatalogFetch.LiveProgress seriesProgress,
                              BooleanSupplier cancelled,
                              CatalogFetch.Listener listener,
                              int parallelism)
            throws Exception {
        return loadCatalog(s, liveProgress, filmsProgress,
                seriesProgress, cancelled, listener, parallelism,
                CatalogFetch.MAX_ATTEMPTS);
    }

    /**
     * maxAttempts par requête (1.6.31) : mode secours /
     * séquentiel simple = 1 essai par requête, dans l'ordre
     * Direct, Films, Séries, catégories (pool de 1). Avant,
     * 6 requêtes x 3 essais x 90 s en séquentiel boîtier
     * donnaient un écran connexion quasi infini.
     */
    public static Result loadCatalog(Source s,
                              CatalogFetch.LiveProgress liveProgress,
                              CatalogFetch.LiveProgress filmsProgress,
                              CatalogFetch.LiveProgress seriesProgress,
                              BooleanSupplier cancelled,
                              CatalogFetch.Listener listener,
                              int parallelism, int maxAttempts)
            throws Exception {
        return loadCatalog(s, liveProgress, filmsProgress,
                seriesProgress, cancelled, listener, parallelism,
                maxAttempts, null);
    }

    /** Comme ci-dessus + callback par section (1.6.32). */
    public static Result loadCatalog(Source s,
                              CatalogFetch.LiveProgress liveProgress,
                              CatalogFetch.LiveProgress filmsProgress,
                              CatalogFetch.LiveProgress seriesProgress,
                              BooleanSupplier cancelled,
                              CatalogFetch.Listener listener,
                              int parallelism, int maxAttempts,
                              SectionCallback sectionCallback)
            throws Exception {
        final int attempts = Math.max(1, maxAttempts);
        final int optionalAttempts = Math.min(
                CatalogFetch.MAX_ATTEMPTS_OPTIONAL, attempts);
        // 1.6.33 : séquentiel strict toujours, quel que soit
        // l'appelant (panneau à 1 connexion ; les sections
        // parallèles smartphone se refusaient mutuellement).
        ExecutorService pool = Executors.newFixedThreadPool(1,
                runnable -> {
                    Thread thread = new Thread(runnable,
                            "donbonbon-catalogue");
                    thread.setDaemon(true);
                    return thread;
                });
        try {
            // 1.6.32 : par section, catégories (petites) juste
            // avant son flux, Direct en premier. En séquentiel
            // (Formuler/secours, panneau 1 connexion) les
            // chaînes sont donc connues/appliquées avant même
            // de demander Films, et les catégories séries ne
            // sont plus reléguées après trois gros flux.
            // Direct : 1 seul essai, borné court (voir
            // streamsOnce) ; son échec ne bloque rien d'autre.
            // 1.6.36 essentiel d'abord : flux Direct AVANT
            // ses catégories (avant : catégories puis flux,
            // l'écran attendait les deux). Séquentiel strict
            // inchangé (1 connexion) ; chaque section est
            // appliquée dès son flux reçu, catégories
            // assignées ensuite par un second callback.
            Future<StreamsResult> liveFuture = pool.submit(
                    () -> streams(s, "get_live_streams", null, false,
                            MAX_LIVE, "", "Direct",
                            "réception des chaînes",
                            1, liveProgress,
                            cancelled, listener));
            Future<Map<String, String>> liveCatsFuture = pool.submit(
                    () -> categories(s, "get_live_categories",
                            "Direct", "catégories du direct",
                            1, liveProgress,
                            cancelled, listener));
            Future<StreamsResult> vodFuture = pool.submit(
                    () -> streams(s, "get_vod_streams", null, true,
                            MAX_VOD, "", "Films",
                            "réception des films",
                            attempts, filmsProgress,
                            cancelled, listener));
            Future<Map<String, String>> vodCatsFuture = pool.submit(
                    () -> categories(s, "get_vod_categories",
                            "Films", "catégories films",
                            optionalAttempts, filmsProgress,
                            cancelled, listener));
            Future<List<Channel>> seriesFuture = pool.submit(
                    () -> loadSeries(s, null, "", seriesProgress,
                            cancelled, listener, attempts));
            Future<Map<String, String>> seriesCatsFuture = pool.submit(
                    () -> categories(s, "get_series_categories",
                            "Séries", "catégories séries",
                            optionalAttempts, seriesProgress,
                            cancelled, listener));

            Result result = new Result();
            // 1.6.32 : aucune section n'est fatale aux autres.
            // Avant, un échec Direct (flux ou catégories, en
            // dernier en séquentiel) annulait/jetait Films et
            // Séries pourtant chargés — retour David secours :
            // « films puis séries OK, catalogue chaînes
            // échoue » et tout était perdu. Chaque section en
            // échec est signalée, l'appelant conserve son
            // repli pour elle seule. Seule l'annulation
            // utilisateur propage.
            try {
                StreamsResult liveStreams = await(liveFuture);
                result.live = liveStreams.channels;
                result.liveComplete = true;
                if (liveStreams.truncated) {
                    result.warning = "Catalogue direct très "
                            + "volumineux : seules les " + MAX_LIVE
                            + " premières chaînes sont chargées.";
                }
            } catch (CatalogFetch.CancelledException e) {
                throw e;
            } catch (Throwable e) {
                result.liveError = errorDetail(e);
            }
            // Catégories best-effort par section (Direct
            // compris : get_live_categories en échec ne tue
            // plus les chaînes), assignées avant callback
            // pour que la section appliquée ait ses rangées.
            // Chaînes utilisables dès maintenant (groupes
            // anciens conservés côté UI), catégories après.
            if (result.liveComplete) {
                notifySection(sectionCallback, "Direct", result);
            }
            result.liveCategories = awaitOptional(liveCatsFuture);
            assignAndJournal(result.live, result.liveCategories,
                    "Direct", listener);
            notifySection(sectionCallback, "Direct", result);
            try {
                result.vod = await(vodFuture).channels;
                result.vodComplete = true;
            } catch (CatalogFetch.CancelledException e) {
                throw e;
            } catch (Throwable e) {
                result.vodError = errorDetail(e);
            }
            if (result.vodComplete) {
                notifySection(sectionCallback, "Films", result);
            }
            result.vodCategories = awaitOptional(vodCatsFuture);
            assignAndJournal(result.vod, result.vodCategories,
                    "Films", listener);
            notifySection(sectionCallback, "Films", result);
            try {
                result.series = await(seriesFuture);
                result.seriesComplete = true;
            } catch (CatalogFetch.CancelledException e) {
                throw e;
            } catch (Throwable e) {
                result.seriesError = errorDetail(e);
            }
            if (result.seriesComplete) {
                notifySection(sectionCallback, "Séries", result);
            }
            result.seriesCategories = awaitOptional(seriesCatsFuture);
            assignAndJournal(result.series, result.seriesCategories,
                    "Séries", listener);
            notifySection(sectionCallback, "Séries", result);
            return result;
        } finally {
            pool.shutdownNow();
        }
    }

    private static void notifySection(SectionCallback callback,
                                      String section, Result result) {
        if (callback == null) return;
        try {
            callback.onSection(section, result);
        } catch (Throwable ignored) {
            // L'application d'une section ne doit jamais
            // empêcher les suivantes de se charger.
        }
    }

    /** Jonction d'une requête parallèle, cause déballée. */
    private static <T> T await(Future<T> future) throws Exception {
        try {
            return future.get();
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CatalogFetch.CancelledException();
        }
    }

    /** Catégories best-effort : échec = carte vide, jamais fatal. */
    private static Map<String, String> awaitOptional(
            Future<Map<String, String>> future) throws Exception {
        try {
            Map<String, String> map = await(future);
            return map == null ? new HashMap<>() : map;
        } catch (CatalogFetch.CancelledException e) {
            throw e;
        } catch (Exception ignored) {
            return new HashMap<>();
        }
    }

    /** Détail d'échec section, sanitisé (messages CatalogFetch). */
    private static String errorDetail(Throwable e) {
        if (e instanceof OutOfMemoryError) {
            return "Section trop volumineuse pour la mémoire "
                    + "de l'appareil ; les autres sections "
                    + "restent utilisables.";
        }
        String message = e.getMessage();
        return message == null || message.isEmpty()
                ? "Chargement de la section impossible." : message;
    }

    /** Statistiques sanitisées d'une requête (journal 1.6.32). */
    private static final class Stats {
        int status = -1;
        long bytes = 0;
        int count = 0;
        long startedMs = System.currentTimeMillis();
    }

    private static void journalStep(
            CatalogFetch.Listener listener, String section,
            String request, Stats stats, Throwable error) {
        if (listener == null) return;
        listener.onStep(section, request, stats.status,
                stats.bytes, stats.count,
                System.currentTimeMillis() - stats.startedMs,
                error);
    }

    /** Noms de catégories assignés après jonction parallèle.
     *  Rend le nombre d'entrées ayant reçu un nom de
     *  catégorie (journal/diagnostic rangées, 1.6.32). */
    public static int assignGroups(List<Channel> channels,
                                     Map<String, String> cats) {
        if (channels == null || cats == null || cats.isEmpty()) {
            return 0;
        }
        // 1.6.41 : category_id parfois "012" vs "12" ou espaces
        // selon les panneaux : correspondance normalisée en
        // repli, sinon chaînes sans groupe et catégories
        // Direct invisibles dans le sélecteur (Z10).
        java.util.Map<String, String> normalized =
                new java.util.HashMap<>();
        for (java.util.Map.Entry<String, String> e : cats.entrySet()) {
            normalized.put(normalizeCategoryId(e.getKey()),
                    e.getValue());
        }
        int assigned = 0;
        for (Channel c : channels) {
            String group = cats.get(c.categoryId);
            if (group == null) {
                group = normalized.get(
                        normalizeCategoryId(c.categoryId));
            }
            if (group != null && !group.trim().isEmpty()) {
                c.group = group;
                assigned++;
            }
        }
        return assigned;
    }

    static String normalizeCategoryId(String id) {
        String value = id == null ? "" : id.trim();
        int i = 0;
        while (i < value.length() - 1 && value.charAt(i) == '0'
                && Character.isDigit(value.charAt(i + 1))) {
            i++;
        }
        return value.substring(i).toLowerCase(java.util.Locale.ROOT);
    }

    private static void assignAndJournal(
            List<Channel> channels, Map<String, String> cats,
            String section, CatalogFetch.Listener listener) {
        int assigned = assignGroups(channels, cats);
        if (listener != null) {
            Stats stats = new Stats();
            stats.count = assigned;
            journalStep(listener, section,
                    "categories_assignees_sur_"
                            + (channels == null ? 0
                                    : channels.size()),
                    stats, null);
        }
    }

    /** Films d'une catégorie (ou tous si categoryId vide), à la demande. */
    public static List<Channel> loadVod(Source s, Map<String, String> cats,
                                        String categoryId) throws Exception {
        return loadVod(s, cats, categoryId, null, null, null);
    }

    public static List<Channel> loadVod(Source s, Map<String, String> cats,
                                        String categoryId,
                                        CatalogFetch.LiveProgress live,
                                        BooleanSupplier cancelled,
                                        CatalogFetch.Listener listener)
            throws Exception {
        return streams(s, "get_vod_streams", cats, true, MAX_VOD,
                categoryId, "Films", "réception des films",
                CatalogFetch.MAX_ATTEMPTS, live, cancelled, listener)
                .channels;
    }

    /** Séries d'une catégorie (ou toutes si vide), à la demande, bornées. */
    public static List<Channel> loadSeries(Source s, Map<String, String> cats,
                                           String categoryId) throws Exception {
        return loadSeries(s, cats, categoryId, null, null, null);
    }

    public static List<Channel> loadSeries(Source s, Map<String, String> cats,
                                           String categoryId,
                                           CatalogFetch.LiveProgress live,
                                           BooleanSupplier cancelled,
                                           CatalogFetch.Listener listener)
            throws Exception {
        return loadSeries(s, cats, categoryId, live, cancelled,
                listener, CatalogFetch.MAX_ATTEMPTS);
    }

    public static List<Channel> loadSeries(Source s, Map<String, String> cats,
                                           String categoryId,
                                           CatalogFetch.LiveProgress live,
                                           BooleanSupplier cancelled,
                                           CatalogFetch.Listener listener,
                                           int maxAttempts)
            throws Exception {
        return CatalogFetch.withRetry("Séries",
                "réception des séries", Math.max(1, maxAttempts),
                live, cancelled, listener, (attempt, max) -> {
                    if (live != null) {
                        live.beginStage("réception des séries",
                                attempt, max);
                    }
                    Stats stats = new Stats();
                    try {
                        List<Channel> out = loadSeriesOnce(
                                s, cats, categoryId, live, stats);
                        stats.count = out.size();
                        journalStep(listener, "Séries",
                                "get_series", stats, null);
                        return out;
                    } catch (Throwable e) {
                        if (live != null) {
                            stats.bytes = Math.max(stats.bytes,
                                    live.bytes());
                        }
                        journalStep(listener, "Séries",
                                "get_series", stats, e);
                        throw e;
                    }
                });
    }

    private static List<Channel> loadSeriesOnce(
            Source s, Map<String, String> cats, String categoryId,
            CatalogFetch.LiveProgress live, Stats stats)
            throws Exception {
        List<Channel> out = new ArrayList<>();
        String url = XtreamUrls.apiUrl(s.server, s.username, s.password,
                "get_series", "category_id", categoryId);
        try (Net.Response response = Net.open(url, null,
                        CatalogFetch.CONNECT_TIMEOUT_MS,
                        CatalogFetch.READ_TIMEOUT_LARGE_MS);
             JsonReader reader = new JsonReader(new BufferedReader(new InputStreamReader(
                     Net.bounded(CatalogFetch.deadlineStream(
                             response.stream,
                             System.currentTimeMillis()
                                     + CatalogFetch.DEADLINE_LARGE_MS),
                             MAX_CATALOG_BYTES),
                     StandardCharsets.UTF_8), 32768))) {
            stats.status = response.statusCode;
            if (live != null) {
                live.attachStream(response.contentLength,
                        response::bytesRead);
            }
            reader.setLenient(true);
            if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                reader.skipValue();
                stats.bytes = response.bytesRead();
                return out;
            }
            reader.beginArray();
            while (reader.hasNext() && out.size() < MAX_SERIES) {
                String seriesId = "";
                String name = "Sans nom";
                String logo = "";
                String catId = "";
                String added = "";
                String lastModified = "";
                String releaseDate = "";
                String year = "";
                String rating = "";
                String rating5 = "";
                String cast = "";
                String director = "";
                String genre = "";
                if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                    reader.skipValue();
                    continue;
                }
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    switch (key) {
                        case "cast":
                        case "actors":
                            cast = nextStringLenient(reader, 1000);
                            break;
                        case "director":
                            director = nextStringLenient(reader, 300);
                            break;
                        case "genre":
                            genre = nextStringLenient(reader, 300);
                            break;
                        case "series_id":
                            seriesId = nextStringLenient(reader, MAX_ID_CHARS);
                            break;
                        case "name":
                            name = nextStringLenient(reader, MAX_NAME_CHARS);
                            break;
                        case "cover":
                            logo = nextStringLenient(reader, MAX_LOGO_CHARS);
                            break;
                        case "category_id":
                        case "category_ids":
                            catId = nextCategoryId(reader);
                            break;
                        case "added":
                            added = nextStringLenient(reader, 64);
                            break;
                        case "last_modified":
                            lastModified = nextStringLenient(reader, 64);
                            break;
                        case "releaseDate":
                        case "releasedate":
                        case "release_date":
                            releaseDate = nextStringLenient(reader, 64);
                            break;
                        case "year":
                            year = nextStringLenient(reader, 16);
                            break;
                        case "rating":
                            rating = nextStringLenient(reader, 16);
                            break;
                        case "rating_5based":
                            rating5 = nextStringLenient(reader, 16);
                            break;
                        default:
                            reader.skipValue();
                            break;
                    }
                }
                reader.endObject();
                if (seriesId.isEmpty()) continue;
                Channel c = new Channel();
                c.name = name.isEmpty() ? "Sans nom" : name;
                c.logo = logo;
                c.series = true;
                c.seriesId = seriesId;
                c.categoryId = catId;
                String group = cats == null ? null : cats.get(catId);
                c.group = group == null ? "" : group;
                c.sourceId = s.id;
                c.catalogIndex = out.size();
                c.addedAtMs = firstDateMs(lastModified, added);
                c.releaseYear = CatalogFilter.extractYear(
                        year, releaseDate, c.name);
                c.rating = CatalogFilter.parseRating(rating, rating5);
                c.cast = cast;
                c.director = director;
                c.genre = genre;
                out.add(c);
                if (live != null && out.size() % 250 == 0) {
                    live.setItems(out.size());
                }
            }
            stats.bytes = response.bytesRead();
        }
        if (live != null) live.setItems(out.size());
        return out;
    }

    /** Épisodes d'une série (get_series_info), bornés, triés saison/épisode. */
    public static List<Channel> loadSeriesEpisodes(Source s, Channel series)
            throws Exception {
        return CatalogFetch.withRetry("Séries",
                "réception des épisodes",
                CatalogFetch.MAX_ATTEMPTS_OPTIONAL, null, null, null,
                (attempt, max) -> loadSeriesEpisodesOnce(s, series));
    }

    private static List<Channel> loadSeriesEpisodesOnce(
            Source s, Channel series) throws Exception {
        List<Channel> out = new ArrayList<>();
        String url = XtreamUrls.apiUrl(s.server, s.username, s.password,
                "get_series_info", "series_id", series.seriesId);
        try (Net.Response response = Net.open(url, null,
                        CatalogFetch.CONNECT_TIMEOUT_MS,
                        CatalogFetch.READ_TIMEOUT_LARGE_MS);
             JsonReader reader = new JsonReader(new BufferedReader(new InputStreamReader(
                     Net.bounded(CatalogFetch.deadlineStream(
                             response.stream,
                             System.currentTimeMillis()
                                     + CatalogFetch.DEADLINE_LARGE_MS),
                             MAX_CATALOG_BYTES),
                     StandardCharsets.UTF_8), 32768))) {
            reader.setLenient(true);
            if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                reader.skipValue();
                return out;
            }
            reader.beginObject();
            while (reader.hasNext()) {
                String key = reader.nextName();
                if (!"episodes".equals(key)
                        || reader.peek() != JsonToken.BEGIN_OBJECT) {
                    reader.skipValue();
                    continue;
                }
                reader.beginObject(); // saisons : "1": [épisodes], "2": [...]
                while (reader.hasNext()) {
                    String season = reader.nextName();
                    if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                        reader.skipValue();
                        continue;
                    }
                    reader.beginArray();
                    while (reader.hasNext() && out.size() < MAX_EPISODES) {
                        String episodeId = "";
                        String title = "";
                        String extension = "mp4";
                        String episodeNum = "";
                        String episodeSeason = "";
                        String added = "";
                        String duration = "";
                        String releaseDate = "";
                        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                            reader.skipValue();
                            continue;
                        }
                        reader.beginObject();
                        while (reader.hasNext()) {
                            String k = reader.nextName();
                            switch (k) {
                                case "id":
                                    episodeId = nextStringLenient(reader, MAX_ID_CHARS);
                                    break;
                                case "title":
                                    title = nextStringLenient(reader, MAX_NAME_CHARS);
                                    break;
                                case "container_extension":
                                    extension = nextStringLenient(reader, 16);
                                    break;
                                case "episode_num":
                                    episodeNum = nextStringLenient(reader, 16);
                                    break;
                                case "season":
                                    episodeSeason = nextStringLenient(reader, 16);
                                    break;
                                case "added":
                                    added = nextStringLenient(reader, 64);
                                    break;
                                case "info":
                                    // Métadonnées imbriquées usuelles :
                                    // durée et date, lues en flux borné.
                                    if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                                        reader.beginObject();
                                        while (reader.hasNext()) {
                                            String ik = reader.nextName();
                                            switch (ik) {
                                                case "duration_secs":
                                                case "duration":
                                                    if (duration.isEmpty()) {
                                                        duration = nextStringLenient(reader, 32);
                                                    } else {
                                                        reader.skipValue();
                                                    }
                                                    break;
                                                case "releasedate":
                                                case "release_date":
                                                case "air_date":
                                                    if (releaseDate.isEmpty()) {
                                                        releaseDate = nextStringLenient(reader, 64);
                                                    } else {
                                                        reader.skipValue();
                                                    }
                                                    break;
                                                default:
                                                    reader.skipValue();
                                                    break;
                                            }
                                        }
                                        reader.endObject();
                                    } else {
                                        reader.skipValue();
                                    }
                                    break;
                                default:
                                    reader.skipValue();
                                    break;
                            }
                        }
                        reader.endObject();
                        if (episodeId.isEmpty()) continue;
                        Channel c = new Channel();
                        c.series = true;
                        c.seriesId = series.seriesId;
                        c.streamId = episodeId;
                        c.group = series.group;
                        c.logo = series.logo;
                        c.sourceId = s.id;
                        c.catalogIndex = out.size();
                        // Saison : clé du groupe « episodes », sinon
                        // champ « season » de l'épisode, sinon inconnue.
                        c.seasonNumber = parseSeasonNumber(season);
                        if (c.seasonNumber < 0) {
                            c.seasonNumber = parseSeasonNumber(episodeSeason);
                        }
                        c.episodeNumber = parseEpisodeNumber(episodeNum);
                        if (c.episodeNumber <= 0) {
                            c.episodeNumber =
                                    Catchup.seasonEpisode(title)[1];
                        }
                        if (c.seasonNumber < 0) {
                            c.seasonNumber =
                                    Catchup.seasonEpisode(title)[0];
                        }
                        c.episodeTitle = title;
                        c.durationSeconds =
                                SeriesSeasons.parseDurationSeconds(duration);
                        c.addedAtMs = firstDateMs(releaseDate, added);
                        c.releaseYear = CatalogFilter.extractYear(
                                releaseDate);
                        String label = c.seasonNumber >= 0
                                ? "S" + c.seasonNumber
                                : "Saison inconnue";
                        if (c.episodeNumber > 0) {
                            label += "E" + c.episodeNumber;
                        }
                        c.name = series.name + " — " + label
                                + (title.isEmpty() ? "" : " · " + title);
                        c.url = XtreamUrls.seriesEpisodeUrl(
                                s.server, s.username, s.password,
                                episodeId, extension);
                        out.add(c);
                    }
                    // Consommer le reste du tableau si plafond atteint.
                    while (reader.hasNext()) reader.skipValue();
                    reader.endArray();
                }
                reader.endObject();
            }
            reader.endObject();
        }
        return out;
    }

    /**
     * Fiche film/série à la demande (1.6.24), jamais pendant le
     * chargement du catalogue : film = get_vod_info
     * (vod_id), série = get_series_info (series_id, bloc
     * « info » seulement, épisodes ignorés ici). Cast,
     * réalisateur, synopsis, genre, note, durée quand le
     * fournisseur les donne ; TitleInfo vide sinon, sans
     * rien inventer. Réponse bornée, réessais optionnels.
     */
    public static TitleInfo loadTitleInfo(Source s, Channel channel)
            throws Exception {
        boolean seriesInfo = channel != null
                && channel.seriesId != null
                && !channel.seriesId.isEmpty()
                && Library.isSeriesContainer(channel);
        String action = seriesInfo ? "get_series_info" : "get_vod_info";
        String param = seriesInfo ? "series_id" : "vod_id";
        String id = seriesInfo ? channel.seriesId
                : channel == null ? "" : channel.streamId;
        if (id == null || id.isEmpty()) return new TitleInfo();
        return CatalogFetch.withRetry("Fiche",
                "réception de la fiche",
                CatalogFetch.MAX_ATTEMPTS_OPTIONAL, null, null, null,
                (attempt, max) -> loadTitleInfoOnce(
                        s, action, param, id));
    }

    private static TitleInfo loadTitleInfoOnce(
            Source s, String action, String param, String id)
            throws Exception {
        Map<String, String> fields = new HashMap<>();
        String url = XtreamUrls.apiUrl(s.server, s.username,
                s.password, action, param, id);
        try (Net.Response response = Net.open(url, null,
                        CatalogFetch.CONNECT_TIMEOUT_MS,
                        CatalogFetch.READ_TIMEOUT_MS);
             JsonReader reader = new JsonReader(new BufferedReader(
                     new InputStreamReader(
                             Net.bounded(CatalogFetch.deadlineStream(
                                     response.stream,
                                     System.currentTimeMillis()
                                             + CatalogFetch
                                                     .DEADLINE_SMALL_MS),
                                     32L * 1024 * 1024),
                             StandardCharsets.UTF_8), 32768))) {
            reader.setLenient(true);
            if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                readInfoObject(reader, fields, 0);
            } else {
                reader.skipValue();
            }
        }
        return TitleInfo.fromMap(fields);
    }

    /** Objet JSON de fiche lu en flux : champs connus gardés
     *  (chaîne/nombre/tableau de chaînes), sous-objets
     *  info/movie_data explorés, le reste ignoré borné. */
    private static void readInfoObject(JsonReader reader,
                                       Map<String, String> fields,
                                       int depth) throws Exception {
        reader.beginObject();
        while (reader.hasNext()) {
            String key = reader.nextName().toLowerCase(
                    java.util.Locale.ROOT);
            JsonToken token = reader.peek();
            if (token == JsonToken.BEGIN_OBJECT && depth < 2
                    && (key.equals("info")
                            || key.equals("movie_data")
                            || key.equals("series_data")
                            || key.equals("data"))) {
                readInfoObject(reader, fields, depth + 1);
            } else if (isInfoField(key)) {
                String value = nextInfoValue(reader);
                if (!value.isEmpty()
                        && !fields.containsKey(key)) {
                    fields.put(key, value);
                }
            } else {
                reader.skipValue();
            }
        }
        reader.endObject();
    }

    private static boolean isInfoField(String key) {
        switch (key) {
            case "cast": case "actors": case "actor":
            case "director": case "directors":
            case "plot": case "description": case "synopsis":
            case "overview": case "genre": case "genres":
            case "rating": case "rating_5based":
            case "duration": case "duration_secs":
            case "releasedate": case "release_date":
            case "year": case "country":
                return true;
            default:
                return false;
        }
    }

    private static String nextInfoValue(JsonReader reader)
            throws Exception {
        JsonToken token = reader.peek();
        if (token == JsonToken.BEGIN_ARRAY) {
            StringBuilder sb = new StringBuilder();
            reader.beginArray();
            int count = 0;
            while (reader.hasNext()) {
                String item = nextStringLenient(reader, 300);
                if (!item.trim().isEmpty() && count < 40) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(item.trim());
                    count++;
                }
            }
            reader.endArray();
            String value = sb.toString();
            return value.length() > 4000
                    ? value.substring(0, 4000) : value;
        }
        return nextStringLenient(reader, 4000);
    }

    /**
     * Programmes passés d'une chaîne via get_simple_data_table.
     * Liste vide si le fournisseur ne le supporte pas (non fatal).
     */
    public static List<ReplayItem> loadReplayListings(Source s, Channel channel)
            throws Exception {
        return CatalogFetch.withRetry("Direct",
                "réception du replay",
                CatalogFetch.MAX_ATTEMPTS_OPTIONAL, null, null, null,
                (attempt, max) -> loadReplayListingsOnce(s, channel));
    }

    private static List<ReplayItem> loadReplayListingsOnce(
            Source s, Channel channel) throws Exception {
        List<ReplayItem> out = new ArrayList<>();
        if (channel.streamId == null || channel.streamId.isEmpty()) return out;
        String url = XtreamUrls.apiUrl(s.server, s.username, s.password,
                "get_simple_data_table", "stream_id", channel.streamId);
        try (Net.Response response = Net.open(url, null,
                        CatalogFetch.CONNECT_TIMEOUT_MS,
                        CatalogFetch.READ_TIMEOUT_MS);
             JsonReader reader = new JsonReader(new BufferedReader(new InputStreamReader(
                     Net.bounded(CatalogFetch.deadlineStream(
                             response.stream,
                             System.currentTimeMillis()
                                     + CatalogFetch.DEADLINE_SMALL_MS),
                             32L * 1024 * 1024),
                     StandardCharsets.UTF_8), 32768))) {
            reader.setLenient(true);
            if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                reader.skipValue();
                return out;
            }
            reader.beginObject();
            while (reader.hasNext()) {
                String key = reader.nextName();
                if (!"epg_listings".equals(key)
                        || reader.peek() != JsonToken.BEGIN_ARRAY) {
                    reader.skipValue();
                    continue;
                }
                reader.beginArray();
                while (reader.hasNext() && out.size() < MAX_REPLAY_ITEMS) {
                    String title = "";
                    long startMs = 0;
                    long stopMs = 0;
                    boolean hasArchive = false;
                    if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                        reader.skipValue();
                        continue;
                    }
                    reader.beginObject();
                    while (reader.hasNext()) {
                        String k = reader.nextName();
                        switch (k) {
                            case "title":
                                title = decodeMaybeBase64(
                                        nextStringLenient(reader, 1000));
                                break;
                            case "start_timestamp":
                                startMs = parseEpochMs(
                                        nextStringLenient(reader, 32));
                                break;
                            case "end_timestamp":
                            case "stop_timestamp":
                                stopMs = parseEpochMs(
                                        nextStringLenient(reader, 32));
                                break;
                            case "has_archive":
                                hasArchive = "1".equals(
                                        nextStringLenient(reader, 8));
                                break;
                            default:
                                reader.skipValue();
                                break;
                        }
                    }
                    reader.endObject();
                    long now = System.currentTimeMillis();
                    if (hasArchive && startMs > 0 && startMs < now) {
                        ReplayItem item = new ReplayItem();
                        item.title = title.isEmpty() ? "Programme" : title;
                        item.startMs = startMs;
                        item.stopMs = stopMs > startMs ? stopMs : startMs + 3600000;
                        out.add(item);
                    }
                }
                while (reader.hasNext()) reader.skipValue();
                reader.endArray();
            }
            reader.endObject();
        }
        out.sort((a, b) -> Long.compare(b.startMs, a.startMs));
        return out;
    }

    /** Saison fournisseur : 0 = spéciaux, -1 = illisible/inconnue. */
    private static int parseSeasonNumber(String value) {
        try {
            int n = Integer.parseInt(value == null ? "" : value.trim());
            return n >= 0 && n <= 999 ? n : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    /** Numéro d'épisode fournisseur, -1 si illisible/inconnu. */
    private static int parseEpisodeNumber(String value) {
        try {
            int n = Integer.parseInt(value == null ? "" : value.trim());
            return n > 0 && n <= 9999 ? n : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    private static long firstDateMs(String... values) {
        for (String value : values) {
            long ms = CatalogFilter.parseDateMs(value);
            if (ms > 0) return ms;
        }
        return 0;
    }

    private static long parseEpochMs(String v) {
        try {
            long n = Long.parseLong(v.trim());
            return n > 10_000_000_000L ? n : n * 1000;
        } catch (Exception e) {
            return 0;
        }
    }

    /** Les titres get_simple_data_table sont souvent en base64. */
    private static String decodeMaybeBase64(String v) {
        if (v == null || v.isEmpty()) return "";
        String trimmed = v.trim();
        if (trimmed.length() >= 8 && trimmed.length() % 4 == 0
                && trimmed.matches("[A-Za-z0-9+/=]+")) {
            try {
                byte[] decoded = android.util.Base64.decode(
                        trimmed, android.util.Base64.DEFAULT);
                String text = new String(decoded, StandardCharsets.UTF_8);
                boolean printable = true;
                for (int i = 0; i < text.length(); i++) {
                    char ch = text.charAt(i);
                    if (ch < 0x20 && ch != '\n' && ch != '\t') {
                        printable = false;
                        break;
                    }
                }
                if (printable && !text.trim().isEmpty()) {
                    String t = text.trim();
                    return t.length() > MAX_NAME_CHARS
                            ? t.substring(0, MAX_NAME_CHARS) : t;
                }
            } catch (Exception ignored) {
            }
        }
        return trimmed.length() > MAX_NAME_CHARS
                ? trimmed.substring(0, MAX_NAME_CHARS) : trimmed;
    }

    private static class StreamsResult {
        final ArrayList<Channel> channels = new ArrayList<>();
        boolean truncated = false;
    }

    /** Catégories lues en flux JSON, bornées, avec réessais. */
    private static Map<String, String> categories(
            Source s, String action, String section, String stage,
            int maxAttempts, CatalogFetch.LiveProgress live,
            BooleanSupplier cancelled, CatalogFetch.Listener listener)
            throws Exception {
        return CatalogFetch.withRetry(section, stage, maxAttempts,
                live, cancelled, listener, (attempt, max) -> {
                    if (live != null) {
                        live.beginStage(stage, attempt, max);
                    }
                    Stats stats = new Stats();
                    try {
                        Map<String, String> out =
                                categoriesOnce(s, action, live, stats);
                        stats.count = out.size();
                        journalStep(listener, section, action,
                                stats, null);
                        return out;
                    } catch (Throwable e) {
                        journalStep(listener, section, action,
                                stats, e);
                        throw e;
                    }
                });
    }

    private static Map<String, String> categoriesOnce(
            Source s, String action, CatalogFetch.LiveProgress live,
            Stats stats) throws Exception {
        Map<String, String> map = new HashMap<>();
        String url = XtreamUrls.apiUrl(s.server, s.username, s.password, action);
        int readTimeout = "get_live_categories".equals(action)
                ? CatalogFetch.READ_TIMEOUT_LIVE_MS
                : CatalogFetch.READ_TIMEOUT_MS;
        try (Net.Response response = Net.open(url, null,
                        CatalogFetch.CONNECT_TIMEOUT_MS,
                        readTimeout);
             JsonReader reader = new JsonReader(new BufferedReader(new InputStreamReader(
                     Net.bounded(CatalogFetch.deadlineStream(
                             response.stream,
                             System.currentTimeMillis()
                                     + CatalogFetch.DEADLINE_SMALL_MS),
                             MAX_CATALOG_BYTES),
                     StandardCharsets.UTF_8), 32768))) {
            stats.status = response.statusCode;
            if (live != null) {
                live.attachStream(response.contentLength,
                        response::bytesRead);
            }
            reader.setLenient(true);
            if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                reader.skipValue();
                stats.bytes = response.bytesRead();
                return map;
            }
            reader.beginArray();
            while (reader.hasNext()) {
                if (map.size() >= MAX_CATEGORIES) break;
                String id = "";
                String name = "";
                if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                    reader.skipValue();
                    continue;
                }
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    if ("category_id".equals(key)
                            || "category_ids".equals(key)) {
                        id = nextCategoryId(reader);
                    } else if ("category_name".equals(key)) {
                        name = nextStringLenient(reader, MAX_NAME_CHARS);
                    } else {
                        reader.skipValue();
                    }
                }
                reader.endObject();
                if (!id.isEmpty()) map.put(id, name);
                if (live != null && map.size() % 250 == 0) {
                    live.setItems(map.size());
                }
            }
            stats.bytes = response.bytesRead();
        }
        if (live != null) live.setItems(map.size());
        return map;
    }

    /**
     * Chaînes/films lus en flux JSON, un objet à la fois : la mémoire ne
     * contient que les entrées conservées (plafonnées), jamais la réponse
     * brute complète.
     */
    private static StreamsResult streams(
            Source s, String action, Map<String, String> cats,
            boolean vod, int maxEntries, String categoryId,
            String section, String stage, int maxAttempts,
            CatalogFetch.LiveProgress live,
            BooleanSupplier cancelled, CatalogFetch.Listener listener)
            throws Exception {
        return CatalogFetch.withRetry(section, stage, maxAttempts,
                live, cancelled, listener, (attempt, max) -> {
                    if (live != null) {
                        live.beginStage(stage, attempt, max);
                    }
                    Stats stats = new Stats();
                    try {
                        StreamsResult out = streamsOnce(s, action,
                                cats, vod, maxEntries, categoryId,
                                live, stats);
                        stats.count = out.channels.size();
                        journalStep(listener, section, action,
                                stats, null);
                        return out;
                    } catch (Throwable e) {
                        if (live != null) {
                            stats.bytes = Math.max(stats.bytes,
                                    live.bytes());
                        }
                        journalStep(listener, section, action,
                                stats, e);
                        throw e;
                    }
                });
    }

    private static StreamsResult streamsOnce(
            Source s, String action, Map<String, String> cats,
            boolean vod, int maxEntries, String categoryId,
            CatalogFetch.LiveProgress live, Stats stats)
            throws Exception {
        StreamsResult result = new StreamsResult();
        result.channels.ensureCapacity(4096);
        // Préfixes d'URL calculés une fois (1.6.12), pas par item.
        String streamPrefix = XtreamUrls.streamPrefix(
                s.server, s.username, s.password, vod);
        String altPrefix = vod ? "" : XtreamUrls.streamPrefix(
                s.server, s.username, s.password, false);
        String url = XtreamUrls.apiUrl(s.server, s.username, s.password,
                action, "category_id", categoryId);
        // Direct borné court (1.6.32, retour Formuler :
        // auth ~0,25 s mais catalogue ~194-210 s) : silence
        // 20 s, essai entier 30 s, 1 seul essai (loadCatalog).
        // Échec = section Direct seule, cache conservé,
        // Films/Séries continuent. Films garde 20 s/90 s.
        int readTimeout = vod
                ? CatalogFetch.READ_TIMEOUT_LARGE_MS
                : CatalogFetch.READ_TIMEOUT_LIVE_MS;
        long deadlineMs = vod
                ? CatalogFetch.DEADLINE_LARGE_MS
                : CatalogFetch.DEADLINE_LIVE_MS;
        try (Net.Response response = Net.open(url, null,
                        CatalogFetch.CONNECT_TIMEOUT_MS,
                        readTimeout);
             JsonReader reader = new JsonReader(new BufferedReader(new InputStreamReader(
                     Net.bounded(CatalogFetch.deadlineStream(
                             response.stream,
                             System.currentTimeMillis()
                                     + deadlineMs),
                             MAX_CATALOG_BYTES),
                     StandardCharsets.UTF_8), 32768))) {
            stats.status = response.statusCode;
            if (live != null) {
                live.attachStream(response.contentLength,
                        response::bytesRead);
            }
            reader.setLenient(true);
            if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                reader.skipValue();
                stats.bytes = response.bytesRead();
                return result;
            }
            reader.beginArray();
            while (reader.hasNext()) {
                if (result.channels.size() >= maxEntries) {
                    result.truncated = true;
                    break;
                }
                String streamId = "";
                String name = "Sans nom";
                String logo = "";
                String tvgId = "";
                String catId = "";
                String extension = "mp4";
                int archiveDays = 0;
                boolean archive = false;
                String added = "";
                String lastModified = "";
                String releaseDate = "";
                String year = "";
                String rating = "";
                String rating5 = "";
                String cast = "";
                String director = "";
                String genre = "";
                if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                    reader.skipValue();
                    continue;
                }
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    switch (key) {
                        case "cast":
                        case "actors":
                            // Direct : métadonnées fiche inutiles,
                            // ne pas les allouer (mémoire
                            // Formuler, 1.6.32).
                            if (vod) {
                                cast = nextStringLenient(reader, 1000);
                            } else {
                                reader.skipValue();
                            }
                            break;
                        case "director":
                            if (vod) {
                                director = nextStringLenient(reader, 300);
                            } else {
                                reader.skipValue();
                            }
                            break;
                        case "genre":
                            if (vod) {
                                genre = nextStringLenient(reader, 300);
                            } else {
                                reader.skipValue();
                            }
                            break;
                        case "stream_id":
                            streamId = nextStringLenient(reader, MAX_ID_CHARS);
                            break;
                        case "name":
                            name = nextStringLenient(reader, MAX_NAME_CHARS);
                            break;
                        case "stream_icon":
                            logo = nextStringLenient(reader, MAX_LOGO_CHARS);
                            break;
                        case "epg_channel_id":
                            // Espaces parasites : le guide
                            // compare après trim des deux côtés.
                            tvgId = nextStringLenient(reader, MAX_ID_CHARS).trim();
                            break;
                        case "category_id":
                        case "category_ids":
                            catId = nextCategoryId(reader);
                            break;
                        case "container_extension":
                            extension = nextStringLenient(reader, 16);
                            break;
                        case "tv_archive":
                            archive = "1".equals(nextStringLenient(reader, 8));
                            break;
                        case "added":
                            added = nextStringLenient(reader, 64);
                            break;
                        case "last_modified":
                            lastModified = nextStringLenient(reader, 64);
                            break;
                        case "releaseDate":
                        case "releasedate":
                        case "release_date":
                            releaseDate = nextStringLenient(reader, 64);
                            break;
                        case "year":
                            year = nextStringLenient(reader, 16);
                            break;
                        case "rating":
                            rating = nextStringLenient(reader, 16);
                            break;
                        case "rating_5based":
                            rating5 = nextStringLenient(reader, 16);
                            break;
                        case "tv_archive_duration":
                            try {
                                archiveDays = Integer.parseInt(
                                        nextStringLenient(reader, 8).trim());
                            } catch (Exception ignored) {
                                archiveDays = 0;
                            }
                            break;
                        default:
                            reader.skipValue();
                            break;
                    }
                }
                reader.endObject();
                if (streamId.isEmpty()) continue;
                Channel c = new Channel();
                c.name = name.isEmpty() ? "Sans nom" : name;
                c.logo = logo;
                c.tvgId = tvgId;
                String group = cats == null ? null : cats.get(catId);
                c.group = group == null ? "" : group;
                c.vod = vod;
                c.streamId = streamId;
                c.categoryId = catId;
                c.archiveDays = archive
                        ? Math.max(1, Math.min(archiveDays, 365)) : 0;
                c.sourceId = s.id;
                c.catalogIndex = result.channels.size();
                c.addedAtMs = firstDateMs(added, lastModified);
                c.releaseYear = CatalogFilter.extractYear(
                        year, releaseDate, c.name);
                c.rating = CatalogFilter.parseRating(rating, rating5);
                if (vod) {
                    c.cast = cast;
                    c.director = director;
                    c.genre = genre;
                }
                if (vod) {
                    c.url = streamPrefix + XtreamUrls.encId(streamId)
                            + "." + XtreamUrls.cleanExt(extension);
                } else {
                    String encodedId = XtreamUrls.encId(streamId);
                    c.url = streamPrefix + encodedId + ".m3u8";
                    c.altUrl = altPrefix + encodedId + ".ts";
                }
                result.channels.add(c);
                if (live != null
                        && result.channels.size() % 250 == 0) {
                    live.setItems(result.channels.size());
                }
            }
            stats.bytes = response.bytesRead();
        }
        if (live != null) live.setItems(result.channels.size());
        return result;
    }

    /**
     * category_id Xtream (1.6.32) : scalaire chez la plupart
     * des panneaux, mais tableau ({@code "category_id":[12]})
     * ou {@code category_ids} chez d'autres, surtout en
     * séries. Avant, un tableau était ignoré en silence :
     * catégorie vide, Séries toutes en « Autre » alors que
     * Films (scalaire) avait ses rangées. Premier élément
     * scalaire retenu, reste ignoré borné.
     */
    private static String nextCategoryId(JsonReader reader)
            throws Exception {
        if (reader.peek() == JsonToken.BEGIN_ARRAY) {
            String first = "";
            reader.beginArray();
            while (reader.hasNext()) {
                if (first.isEmpty()) {
                    first = nextStringLenient(reader, MAX_ID_CHARS);
                } else {
                    reader.skipValue();
                }
            }
            reader.endArray();
            return first.trim();
        }
        return nextStringLenient(reader, MAX_ID_CHARS).trim();
    }

    /**
     * Lit une valeur JSON en chaîne bornée, qu'elle soit chaîne, nombre,
     * booléen ou null (les serveurs Xtream mélangent les types).
     */
    private static String nextStringLenient(JsonReader reader, int maxChars)
            throws Exception {
        JsonToken token = reader.peek();
        String value;
        switch (token) {
            case STRING:
            case NUMBER:
                value = reader.nextString();
                break;
            case BOOLEAN:
                value = Boolean.toString(reader.nextBoolean());
                break;
            case NULL:
                reader.nextNull();
                value = "";
                break;
            default:
                reader.skipValue();
                value = "";
                break;
        }
        if (value == null) return "";
        return value.length() > maxChars ? value.substring(0, maxChars) : value;
    }
}
