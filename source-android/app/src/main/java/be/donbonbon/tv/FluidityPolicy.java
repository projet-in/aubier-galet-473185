package be.donbonbon.tv;

import java.util.Locale;

/**
 * Fluidité zapping + transition Films/Séries (1.6.36 /
 * 1.7.33), logique pure testable hors Android.
 *
 * <p>Zapping : un premier zap part immédiatement ; les zaps
 * qui s'enchaînent dans la fenêtre rapide sont fusionnés
 * (seule la dernière chaîne demandée ouvre un flux, après un
 * court délai de stabilisation). Aucun préchargement du flux
 * voisin : limite 1 connexion du fournisseur respectée, un
 * seul flux à la fois, l'ancien est fermé avant le nouveau.
 *
 * <p>Direct Xtream : le flux .ts continu est préféré au
 * .m3u8 HLS pour démarrer (pas de manifeste ni de segment à
 * attendre), avec repli automatique sur le .m3u8 en cas
 * d'erreur. L'identité de la chaîne (clé favoris/récents,
 * cache) reste l'URL primaire : seul le choix à la lecture
 * change. Films/épisodes inchangés.
 */
public final class FluidityPolicy {

    /** Fenêtre pendant laquelle un zap est « rapide ». */
    public static final long RAPID_ZAP_WINDOW_MS = 1_000L;
    /** Stabilisation avant d'ouvrir le flux final d'un zap
     *  rapide (les intermédiaires n'ouvrent aucune connexion). */
    public static final long RAPID_ZAP_SETTLE_MS = 350L;

    // Buffers lecteur (DefaultLoadControl) : démarrage et
    // reprise après rebuffer courts pour le direct, plafond
    // borné pour boîtier 2 Go. Défauts ExoPlayer : 2 500 ms
    // avant lecture, 5 000 ms après rebuffer, 50 s de buffer.
    public static final int BUFFER_MIN_MS = 15_000;
    public static final int BUFFER_MAX_MS = 30_000;
    public static final int BUFFER_FOR_PLAYBACK_MS = 1_000;
    public static final int BUFFER_AFTER_REBUFFER_MS = 2_000;

    // Délais HTTP du lecteur : une connexion qui ne s'établit
    // pas échoue vite (repli .ts -> .m3u8 ou erreur claire)
    // au lieu d'attendre les 8 s par défaut. Lecture : un
    // flux direct continu envoie en permanence ; 8 s sans
    // octet = flux mort.
    public static final int PLAYER_CONNECT_TIMEOUT_MS = 5_000;
    public static final int PLAYER_READ_TIMEOUT_MS = 8_000;

    /** Cible bord du direct HLS (repli .m3u8) : proche du
     *  bord sans exiger le tout dernier segment. */
    public static final long LIVE_TARGET_OFFSET_MS = 3_000L;

    private FluidityPolicy() {}

    /**
     * Délai avant d'ouvrir le flux demandé : 0 pour un zap
     * isolé (ou le premier), stabilisation pour un zap qui
     * suit de près le démarrage précédent.
     */
    public static long zapDelayMs(long nowMs,
                                  long lastStreamStartMs) {
        if (lastStreamStartMs <= 0) return 0L;
        long since = nowMs - lastStreamStartMs;
        if (since < 0 || since >= RAPID_ZAP_WINDOW_MS) return 0L;
        return RAPID_ZAP_SETTLE_MS;
    }

    /** URL à ouvrir en premier pour cet élément. */
    public static String preferredUrl(Channel c) {
        if (c == null) return "";
        if (preferAltTs(c)) return c.altUrl;
        return c.url == null ? "" : c.url;
    }

    /** URL de repli si la première échoue ("" = aucun). */
    public static String fallbackUrl(Channel c) {
        if (c == null) return "";
        if (preferAltTs(c)) return c.url == null ? "" : c.url;
        return c.altUrl == null ? "" : c.altUrl;
    }

    /**
     * Direct avec variante .ts : la préférer au .m3u8.
     * Jamais pour un film/épisode (vod/series), un replay
     * transitoire ou une URL déjà .ts.
     */
    public static boolean preferAltTs(Channel c) {
        if (c == null || c.vod || c.series
                || c.transientPlayback) {
            return false;
        }
        return isTsUrl(c.altUrl) && isHlsUrl(c.url);
    }

    static boolean isTsUrl(String url) {
        return pathEndsWith(url, ".ts");
    }

    static boolean isHlsUrl(String url) {
        return pathEndsWith(url, ".m3u8");
    }

    private static boolean pathEndsWith(String url, String ext) {
        if (url == null) return false;
        String u = url.trim().toLowerCase(Locale.ROOT);
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        int hash = u.indexOf('#');
        if (hash >= 0) u = u.substring(0, hash);
        return u.endsWith(ext);
    }

    /**
     * Clé de cache du résultat de liste Films/Séries :
     * identité + taille du catalogue source et paramètres
     * d'affichage. Tout changement de catalogue (nouvelle
     * liste) ou de paramètre invalide naturellement.
     */
    public static String listCacheKey(String tab, String category,
                                      String query, String sort,
                                      int year,
                                      boolean favoritesOnly,
                                      int displayLimit,
                                      int baseIdentity,
                                      int baseSize,
                                      long favoritesStamp,
                                      long recentsStamp) {
        return tab + '|' + nullSafe(category) + '|'
                + nullSafe(query) + '|' + nullSafe(sort) + '|'
                + year + '|' + (favoritesOnly ? 1 : 0) + '|'
                + displayLimit + '|' + baseIdentity + '|'
                + baseSize + '|' + favoritesStamp + '|'
                + recentsStamp;
    }

    private static String nullSafe(String s) {
        return s == null ? "" : s;
    }

    // ---- Fluidité navigation boîtier (1.6.40 / 1.7.37) ----
    /** Deux focus carte rapprochés = défilement D-pad rapide :
     *  défilement instantané plutôt que smoothScroll relancé
     *  à chaque appui (animation qui chasse le focus). */
    public static final long RAPID_FOCUS_MS = 280L;
    /** Hero Films/Séries : coalescence en navigation rapide,
     *  seul l'élément final est rendu (texte/affiche). */
    public static final long HERO_DEBOUNCE_MS = 120L;

    public static boolean focusScrollInstant(long lastFocusMs,
                                             long nowMs) {
        return lastFocusMs > 0 && nowMs >= lastFocusMs
                && nowMs - lastFocusMs < RAPID_FOCUS_MS;
    }

    /** Ligne journal durées connexion, sanitisée (aucune
     *  URL, aucun identifiant, durées seulement). -1 = étape
     *  non franchie/non mesurée. */
    public static String connectionTimingLogLine(
            long cacheMs, long authMs, long directMs,
            long filmsMs, long seriesMs, long totalMs) {
        return "connexion-durees cache_ms=" + cacheMs
                + " auth_ms=" + authMs
                + " direct_ms=" + directMs
                + " films_ms=" + filmsMs
                + " series_ms=" + seriesMs
                + " total_ms=" + totalMs;
    }
}
