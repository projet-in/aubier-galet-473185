package be.donbonbon.tv;

/**
 * Politique de session fournisseur (1.6.33 / 1.7.30), logique
 * pure testable hors Android.
 *
 * Retour David smartphone 1.6.32 : Direct/Films/Séries OK une
 * fois, sortie/rentrée = reconnexion imposée, puis Films seul,
 * puis rien. Hypothèse : panneau limité à 1 connexion, sessions
 * précédentes pas encore libérées côté fournisseur, et
 * rechargements automatiques répétés (cache partiel/ancien,
 * onglet, réessais, requêtes parallèles smartphone) qui
 * déclenchent refus/rate-limit (401/403/429) en cascade.
 *
 * Règles 1.6.33 :
 * <ul>
 *   <li>réouverture/bascule de source : catalogue local affiché
 *       tel quel, AUCUNE reconnexion automatique, quel que soit
 *       son âge ou les sections manquantes ; seul le bouton
 *       Actualiser (ou le secours, ou une source sans aucun
 *       cache) ouvre une connexion fournisseur ;</li>
 *   <li>une seule requête fournisseur à la fois, partout
 *       (single-flight global, voir CatalogFetch), 1 seul essai
 *       par requête : aucun réessai automatique ne martèle un
 *       panneau à 1 connexion ;</li>
 *   <li>après un échec, refroidissement PERSISTÉ par source
 *       (survit à la sortie/rentrée) : 429 = 5 min (ou
 *       Retry-After du serveur, borné), 401/403 et refus
 *       d'identifiants = 2 min, autre échec = 45 s. Pendant le
 *       refroidissement, même Actualiser n'ouvre aucune
 *       connexion : message avec le temps restant ;</li>
 *   <li>succès de connexion = refroidissement effacé et heure
 *       du dernier succès persistée (session connue bonne).</li>
 * </ul>
 * Aucune donnée sensible ici : codes HTTP et délais seulement.
 */
public final class SessionPolicy {

    /** Rate-limit fournisseur : long refroidissement. */
    public static final long COOLDOWN_429_MS = 300_000L;
    /** Refus d'accès/identifiants : ne pas réessayer vite. */
    public static final long COOLDOWN_REFUSED_MS = 120_000L;
    /** Autre échec (timeout, 5xx, réponse vide/illisible). */
    public static final long COOLDOWN_GENERIC_MS = 45_000L;
    /** Retry-After serveur accepté au maximum. */
    public static final long MAX_RETRY_AFTER_MS = 900_000L;

    private SessionPolicy() {}

    /**
     * Refroidissement après un échec fournisseur.
     *
     * @param httpCode code HTTP, -1 si sans objet
     * @param refused  refus d'identifiants/accès sans code HTTP
     *                 (auth=0 Xtream, MAC refusée Stalker…)
     * @param retryAfterMs en-tête Retry-After converti, 0 si absent
     */
    public static long cooldownMs(int httpCode, boolean refused,
                                  long retryAfterMs) {
        if (httpCode == 429) {
            long server = Math.max(0L,
                    Math.min(MAX_RETRY_AFTER_MS, retryAfterMs));
            return Math.max(COOLDOWN_429_MS, server);
        }
        if (httpCode == 401 || httpCode == 403 || refused) {
            return COOLDOWN_REFUSED_MS;
        }
        return COOLDOWN_GENERIC_MS;
    }

    /** Millisecondes de refroidissement restantes (0 = libre). */
    public static long remainingMs(long cooldownUntilMs, long nowMs) {
        return cooldownUntilMs <= nowMs
                ? 0L : cooldownUntilMs - nowMs;
    }

    /** Une connexion fournisseur explicite est-elle permise ? */
    public static boolean connectionAllowed(long cooldownUntilMs,
                                            long nowMs) {
        return remainingMs(cooldownUntilMs, nowMs) <= 0L;
    }

    /** Secondes restantes arrondies au supérieur (affichage). */
    public static long remainingSeconds(long cooldownUntilMs,
                                        long nowMs) {
        long left = remainingMs(cooldownUntilMs, nowMs);
        return left <= 0L ? 0L : (left + 999L) / 1000L;
    }

    /**
     * Réouverture avec catalogue local utilisable (au moins une
     * section intègre) : affichage seul, aucune reconnexion
     * automatique — même cache ancien ou partiel. Les sections
     * déjà chargées ne sont jamais rechargées automatiquement.
     */
    public static boolean reopenCacheOnly(boolean usableCache,
                                          boolean explicitRefresh) {
        return usableCache && !explicitRefresh;
    }

    /** Requêtes fournisseur simultanées : toujours 1. */
    public static int parallelism() {
        return 1;
    }

    /** Essais automatiques par requête fournisseur : toujours 1. */
    public static int attempts() {
        return 1;
    }

    /**
     * Retry-After (secondes) -> millisecondes bornées.
     * Forme date HTTP non gérée (rare chez ces panneaux) : 0.
     */
    public static long parseRetryAfterMs(String headerValue) {
        if (headerValue == null) return 0L;
        try {
            long seconds = Long.parseLong(headerValue.trim());
            if (seconds <= 0L) return 0L;
            return Math.min(MAX_RETRY_AFTER_MS, seconds * 1000L);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /** Ligne de journal sanitisée : événement, code, délais. */
    public static String logLine(String event, int httpCode,
                                 long cooldownMs, long remainingMs) {
        String clean = event == null ? "-"
                : event.replaceAll("[^A-Za-z0-9_\\-]", "_");
        if (clean.length() > 40) clean = clean.substring(0, 40);
        return "session evenement=" + clean
                + " http=" + (httpCode > 0
                        ? String.valueOf(httpCode) : "-")
                + " refroidissement_s=" + (Math.max(0L, cooldownMs)
                        / 1000L)
                + " restant_s=" + ((Math.max(0L, remainingMs)
                        + 999L) / 1000L);
    }
}
