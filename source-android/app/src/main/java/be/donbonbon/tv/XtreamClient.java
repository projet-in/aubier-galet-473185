package be.donbonbon.tv;

import android.util.JsonReader;
import android.util.JsonToken;

import org.json.JSONObject;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
        /** Catégories (id -> nom), chargées d'emblée car légères. */
        public Map<String, String> liveCategories = new HashMap<>();
        public Map<String, String> vodCategories = new HashMap<>();
        public Map<String, String> seriesCategories = new HashMap<>();
        /** Avertissement non fatal à montrer (troncature…), ou "". */
        public String warning = "";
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
        long started = System.currentTimeMillis();
        try {
            return CatalogFetch.withRetry("Connexion",
                    "connexion à la source",
                    CatalogFetch.MAX_ATTEMPTS, live, cancelled,
                    listener, (attempt, max) -> {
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
                                System.currentTimeMillis()
                                        + CatalogFetch.DEADLINE_SMALL_MS);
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

    /**
     * Étape 2 : catalogue Direct Xtream, à n'appeler qu'après
     * {@link #authenticate} réussi. Chaque requête a ses délais
     * courts, ses réessais limités et sa progression réelle.
     */
    public static Result loadCatalog(Source s,
                              CatalogFetch.LiveProgress live,
                              BooleanSupplier cancelled,
                              CatalogFetch.Listener listener)
            throws Exception {
        Result result = new Result();
        result.liveCategories = categories(s, "get_live_categories",
                "Direct", "catégories du direct",
                CatalogFetch.MAX_ATTEMPTS, live, cancelled, listener);
        StreamsResult liveStreams = streams(s, "get_live_streams",
                result.liveCategories, false, MAX_LIVE, "",
                "Direct", "réception des chaînes",
                CatalogFetch.MAX_ATTEMPTS, live, cancelled, listener);
        result.live = liveStreams.channels;
        if (liveStreams.truncated) {
            result.warning = "Catalogue direct très volumineux : seules les "
                    + MAX_LIVE + " premières chaînes sont chargées.";
        }

        // Optimisation 1.1.0 : films et séries ne sont PAS chargés
        // d'emblée. Seules leurs catégories (légères) le sont ; le contenu
        // se charge à la demande, par catégorie, quand l'utilisateur
        // ouvre l'onglet Films ou Séries. Best-effort : un fournisseur
        // sans VOD/séries ne bloque pas le direct.
        // Catégories films/séries : best-effort, réessais réduits
        // pour ne pas retarder le Direct si l'étape traîne ; leur
        // échec est journalisé (sanitisé) par l'écouteur.
        try {
            result.vodCategories = categories(s, "get_vod_categories",
                    "Direct", "catégories films",
                    CatalogFetch.MAX_ATTEMPTS_OPTIONAL, live,
                    cancelled, listener);
        } catch (CatalogFetch.CancelledException e) {
            throw e;
        } catch (Exception ignored) {
            result.vodCategories = new HashMap<>();
        }
        try {
            result.seriesCategories = categories(s,
                    "get_series_categories", "Direct",
                    "catégories séries",
                    CatalogFetch.MAX_ATTEMPTS_OPTIONAL, live,
                    cancelled, listener);
        } catch (CatalogFetch.CancelledException e) {
            throw e;
        } catch (Exception ignored) {
            result.seriesCategories = new HashMap<>();
        }
        return result;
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
        return CatalogFetch.withRetry("Séries",
                "réception des séries", CatalogFetch.MAX_ATTEMPTS,
                live, cancelled, listener, (attempt, max) -> {
                    if (live != null) {
                        live.beginStage("réception des séries",
                                attempt, max);
                    }
                    return loadSeriesOnce(s, cats, categoryId, live);
                });
    }

    private static List<Channel> loadSeriesOnce(
            Source s, Map<String, String> cats, String categoryId,
            CatalogFetch.LiveProgress live) throws Exception {
        List<Channel> out = new ArrayList<>();
        String url = XtreamUrls.apiUrl(s.server, s.username, s.password,
                "get_series", "category_id", categoryId);
        try (Net.Response response = Net.open(url, null,
                        CatalogFetch.CONNECT_TIMEOUT_MS,
                        CatalogFetch.READ_TIMEOUT_MS);
             JsonReader reader = new JsonReader(new InputStreamReader(
                     Net.bounded(CatalogFetch.deadlineStream(
                             response.stream,
                             System.currentTimeMillis()
                                     + CatalogFetch.DEADLINE_LARGE_MS),
                             MAX_CATALOG_BYTES),
                     StandardCharsets.UTF_8))) {
            if (live != null) {
                live.attachStream(response.contentLength,
                        response::bytesRead);
            }
            reader.setLenient(true);
            if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                reader.skipValue();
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
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    switch (key) {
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
                            catId = nextStringLenient(reader, MAX_ID_CHARS);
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
                out.add(c);
                if (live != null && out.size() % 250 == 0) {
                    live.setItems(out.size());
                }
            }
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
                        CatalogFetch.READ_TIMEOUT_MS);
             JsonReader reader = new JsonReader(new InputStreamReader(
                     Net.bounded(CatalogFetch.deadlineStream(
                             response.stream,
                             System.currentTimeMillis()
                                     + CatalogFetch.DEADLINE_LARGE_MS),
                             MAX_CATALOG_BYTES),
                     StandardCharsets.UTF_8))) {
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
             JsonReader reader = new JsonReader(new InputStreamReader(
                     Net.bounded(CatalogFetch.deadlineStream(
                             response.stream,
                             System.currentTimeMillis()
                                     + CatalogFetch.DEADLINE_SMALL_MS),
                             32L * 1024 * 1024),
                     StandardCharsets.UTF_8))) {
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
        final List<Channel> channels = new ArrayList<>();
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
                    return categoriesOnce(s, action, live);
                });
    }

    private static Map<String, String> categoriesOnce(
            Source s, String action, CatalogFetch.LiveProgress live)
            throws Exception {
        Map<String, String> map = new HashMap<>();
        String url = XtreamUrls.apiUrl(s.server, s.username, s.password, action);
        try (Net.Response response = Net.open(url, null,
                        CatalogFetch.CONNECT_TIMEOUT_MS,
                        CatalogFetch.READ_TIMEOUT_MS);
             JsonReader reader = new JsonReader(new InputStreamReader(
                     Net.bounded(CatalogFetch.deadlineStream(
                             response.stream,
                             System.currentTimeMillis()
                                     + CatalogFetch.DEADLINE_SMALL_MS),
                             MAX_CATALOG_BYTES),
                     StandardCharsets.UTF_8))) {
            if (live != null) {
                live.attachStream(response.contentLength,
                        response::bytesRead);
            }
            reader.setLenient(true);
            if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                reader.skipValue();
                return map;
            }
            reader.beginArray();
            while (reader.hasNext()) {
                if (map.size() >= MAX_CATEGORIES) break;
                String id = "";
                String name = "";
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    if ("category_id".equals(key)) {
                        id = nextStringLenient(reader, MAX_ID_CHARS);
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
                    return streamsOnce(s, action, cats, vod,
                            maxEntries, categoryId, live);
                });
    }

    private static StreamsResult streamsOnce(
            Source s, String action, Map<String, String> cats,
            boolean vod, int maxEntries, String categoryId,
            CatalogFetch.LiveProgress live) throws Exception {
        StreamsResult result = new StreamsResult();
        String url = XtreamUrls.apiUrl(s.server, s.username, s.password,
                action, "category_id", categoryId);
        try (Net.Response response = Net.open(url, null,
                        CatalogFetch.CONNECT_TIMEOUT_MS,
                        CatalogFetch.READ_TIMEOUT_MS);
             JsonReader reader = new JsonReader(new InputStreamReader(
                     Net.bounded(CatalogFetch.deadlineStream(
                             response.stream,
                             System.currentTimeMillis()
                                     + CatalogFetch.DEADLINE_LARGE_MS),
                             MAX_CATALOG_BYTES),
                     StandardCharsets.UTF_8))) {
            if (live != null) {
                live.attachStream(response.contentLength,
                        response::bytesRead);
            }
            reader.setLenient(true);
            if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                reader.skipValue();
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
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    switch (key) {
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
                            tvgId = nextStringLenient(reader, MAX_ID_CHARS);
                            break;
                        case "category_id":
                            catId = nextStringLenient(reader, MAX_ID_CHARS);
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
                String group = cats.get(catId);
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
                    c.url = XtreamUrls.vodStreamUrl(s.server, s.username, s.password,
                            streamId, extension);
                } else {
                    c.url = XtreamUrls.liveStreamUrl(
                            s.server, s.username, s.password, streamId);
                    c.altUrl = XtreamUrls.liveStreamAltUrl(
                            s.server, s.username, s.password, streamId);
                }
                result.channels.add(c);
                if (live != null
                        && result.channels.size() % 250 == 0) {
                    live.setItems(result.channels.size());
                }
            }
        }
        if (live != null) live.setItems(result.channels.size());
        return result;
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
