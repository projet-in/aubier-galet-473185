package be.donbonbon.tv;

/**
 * Garde-fou global connexion/catalogue (1.6.30 / 1.7.27),
 * logique pure testable hors Android.
 *
 * Régression 1.6.28/1.6.29 sur Formuler : écran « Connexion »
 * en boucle quasi infinie. Causes cumulées possibles, toutes
 * bornées ici : réessais par requête sans date limite globale
 * (auth 3 essais, sections 3 x 120 s, séquentiel boîtier =
 * plus de 10 minutes), parallélisme 2 au premier chargement
 * boîtier faible, connexions keep-alive réutilisées vers un
 * panneau à 1 connexion, et réessai automatique d'une section
 * Films/Séries incomplète dès qu'un rendu/onglet repassait.
 *
 * Règles 1.6.32 : connexion vérifiée en 15 s maximum
 * (compte à rebours affiché conservé à la demande de David ;
 * à zéro, sortie vers cache/secours/sources, aucune relance
 * automatique), chargement
 * total en 240 s maximum (section relancée : 150 s), lecture
 * du cache local en 12 s maximum (1.6.35 : le budget cache
 * de 90 s de la 1.6.34 laissait le Formuler attendre sur un
 * cache absent/illisible en pratique). Au-delà, l'écran se débloque
 * toujours : cache/ancien catalogue conservé et utilisable,
 * erreur claire, Réessayer / Utiliser le cache / Mes sources.
 * Aucun réessai automatique de section avant le délai de
 * refroidissement ; seuls Réessayer et Actualiser relancent.
 */
public final class LoadWatchdog {

    /** Étape 1 (connexion vérifiée) : borne globale. */
    public static final long CONNECTION_MS = 15_000L;
    /** Chargement complet (connexion + catalogue) : borne. */
    public static final long TOTAL_MS = 240_000L;
    /** Section Films/Séries relancée depuis un onglet. */
    public static final long SECTION_MS = 150_000L;
    /** Lecture/décodage du cache local avant tout réseau.
     *  Borne de dernier recours quand un cache présent et
     *  plausible est anormalement lent à lire ; cache absent,
     *  illisible ou vide = décision immédiate (probe meta,
     *  voir CatalogCache) et sortie de la phase en moins de
     *  2 s vers la connexion, sans jamais attendre ce budget.
     *  1.6.35 : 12 s, plus jamais 90 s. */
    public static final long CACHE_READ_MS = 12_000L;
    /** Décision cache (absent/illisible/vide/présent) : borne
     *  visée, probe meta + stat des chunks seulement. */
    public static final long CACHE_DECISION_MS = 2_000L;

    /**
     * Budget de la phase cache : 0 si aucun fichier cache
     * (on n'entre même pas dans la phase, direction la
     * connexion et son compte à rebours de 15 s), sinon la
     * borne de lecture courte. Un cache présent mais
     * illisible/vide sort dès la décision connue, sans
     * consommer ce budget.
     */
    public static long cachePhaseBudgetMs(boolean cachePresent) {
        return cachePresent ? CACHE_READ_MS : 0L;
    }

    /**
     * Budget restant après décision cache : absent, illisible
     * ou vide = 0 (connexion immédiate, aucun watchdog
     * cache) ; présent plausible = borne de lecture courte.
     */
    public static long cacheDecisionBudgetMs(String status) {
        return "present".equals(status) || "v2".equals(status)
                || "v2-partiel".equals(status)
                || "v1".equals(status)
                ? CACHE_READ_MS : 0L;
    }

    /** Décision cache = connexion immédiate sans attendre ? */
    public static boolean cacheDecisionConnectNow(String status) {
        return cacheDecisionBudgetMs(status) == 0L;
    }

    /** Ligne de journal sanitisée de la décision cache. */
    public static String cacheDecisionLogLine(String status,
                                              long durationMs,
                                              long fileBytes) {
        String clean = status == null ? "absent"
                : status.replaceAll("[^A-Za-z0-9_\\-]", "_");
        if (clean.length() > 24) clean = clean.substring(0, 24);
        return "cache decision statut=" + clean
                + " action=" + (cacheDecisionConnectNow(status)
                        ? "connexion-immediate" : "lecture")
                + " budget_s=" + (cacheDecisionBudgetMs(status)
                        / 1000L)
                + " duree_ms=" + Math.max(0L, durationMs)
                + " octets=" + Math.max(0L, fileBytes);
    }
    /** Pas de réessai automatique d'une section en échec
     *  avant ce délai (anti-boucle écran connexion). */
    public static final long AUTO_RETRY_COOLDOWN_MS = 90_000L;

    private LoadWatchdog() {}

    public static long deadline(long startedMs, long limitMs) {
        return startedMs + Math.max(0L, limitMs);
    }

    public static boolean expired(long nowMs, long deadlineMs) {
        return deadlineMs > 0 && nowMs >= deadlineMs;
    }

    /** Secondes restantes avant arrêt automatique (0 = échu). */
    public static long remainingSeconds(long nowMs,
                                        long deadlineMs) {
        if (deadlineMs <= 0) return 0;
        long left = deadlineMs - nowMs;
        return left <= 0 ? 0 : (left + 999L) / 1000L;
    }

    /**
     * Réessai automatique d'une section après échec
     * (1.6.31) : jamais. Avant, un refroidissement de 90 s
     * suffisait puis l'ouverture d'un onglet/rendu relançait
     * authentification + section, ce qui entretenait la
     * boucle connexion sur Formuler (panneau 1 connexion).
     * Seules les actions explicites relancent : Réessayer,
     * Actualiser, Connexion directe (secours).
     */
    public static boolean sectionAutoRetryAllowed(
            long lastFailureMs) {
        // 1.6.33 : jamais, même sans échec connu. Après une
        // réouverture sur cache partiel, lastFailureMs repartait
        // à 0 (mémoire) et l'ouverture d'un onglet relançait
        // authentification + section. Seul Actualiser relance.
        return false;
    }

    /** Réessai automatique autorisé ? Non pendant le
     *  refroidissement qui suit un échec de section.
     *  Conservé pour compatibilité ; le chemin section
     *  utilise {@link #sectionAutoRetryAllowed(long)}. */
    public static boolean autoRetryAllowed(long lastFailureMs,
                                           long nowMs) {
        return lastFailureMs <= 0
                || nowMs - lastFailureMs
                        >= AUTO_RETRY_COOLDOWN_MS;
    }

    /** Message d'arrêt automatique, clair et sans adresse. */
    public static String timeoutMessage(boolean connectionPhase,
                                        boolean cacheReadPhase,
                                        boolean hasCache,
                                        long elapsedMs) {
        long seconds = Math.max(1L,
                Math.round(elapsedMs / 1000.0));
        String what = cacheReadPhase
                ? "La lecture du catalogue local"
                : connectionPhase
                        ? "La connexion au serveur"
                        : "Le chargement du catalogue";
        StringBuilder sb = new StringBuilder();
        sb.append(what).append(" n'a pas abouti après ")
                .append(seconds).append(" s : arrêt automatique ")
                .append("pour ne pas rester bloqué sur cet écran.");
        if (hasCache) {
            sb.append(" Le catalogue local/ancien est conservé "
                    + "et utilisable tout de suite.");
        } else {
            sb.append(" Aucun catalogue local utilisable n'est "
                    + "disponible pour cette source.");
        }
        sb.append(" Vérifie ta connexion et l'adresse de la "
                + "source, puis réessaie.");
        return sb.toString();
    }
}
